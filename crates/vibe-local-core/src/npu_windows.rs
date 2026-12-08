//! Windows NPU probe: two-stage DXCore hardware discovery + runtime
//! DLL checks.
//!
//! Stage 1 — hardware discovery via `DXCore.dll` (System32):
//! `DXCoreCreateAdapterFactory` -> `CreateAdapterList` (all adapters) ->
//! per adapter: `InstanceLuid` (dedup), `IsHardware == true`,
//! `HardwareID.vendor_id` + `DriverDescription` for vendor
//! classification (0x8086 Intel, 0x1022 AMD, 0x17CB Qualcomm), and
//! exclusion of adapters advertising `D3D12_GRAPHICS` / `D3D11_GRAPHICS`.
//!
//! NOTE on the locked procedure: it names `DXCORE_HARDWARE_TYPE_ATTRIBUTE_NPU`
//! and `DXCORE_ADAPTER_ATTRIBUTE_D3D12_GENERIC_ML` as `CreateAdapterList`
//! filters. Their GUID values could NOT be verified from any primary
//! source reachable from this sandbox (the compatibility layer's
//! `dxcore_interface.h` v10.17 predates the NPU additions; the platform
//! documentation documents the property enum but not these attribute GUIDs), so they are deliberately NOT
//! hardcoded here — a wrong GUID would silently return zero adapters and
//! look like "no NPU". The probe instead enumerates all adapters and
//! applies the same filters per adapter, using only GUIDs verified from
//! the compatibility layer's header and property IDs verified from the
//! platform documentation. A
//! follow-up can add the attribute-filtered queries once the GUIDs are
//! confirmed against the local Windows SDK `dxcore.h`.
//!
//! Stage 2 — runtime DLL probes via `LoadLibraryExW`:
//! - DirectML: `DirectML.dll` (NPU execution needs Win11 24H2+ and
//!   DirectML >= 1.15.2; the version is NOT checked by this probe, only
//!   presence).
//! - OpenVINO (Intel NPU): `ze_loader.dll` (System32) + runtime check via
//!   `openvino_intel_npu_plugin.dll` alongside `openvino_c.dll` /
//!   `openvino.dll`.
//! - Qualcomm QNN (Windows ARM64): `QnnHtp.dll` (+ `QnnHtpPrepare.dll`
//!   when online graph prep is used).
//!
//! Windows-only. The COM vtable layout follows `dxcore_interface.h`
//! (DirectX-Headers); it is type-checked for the Windows target but has
//! never run on real hardware — verify on first Windows build.
//!
//! No new dependencies: raw `extern "system"` FFI, the same pattern as
//! `hardware::windows_lib_present`.

use std::ffi::{OsStr, c_void};
use std::os::windows::ffi::OsStrExt;

use crate::device::NpuKind;

type HResult = i32;
const S_OK: HResult = 0;

/// PCI-SIG vendor IDs for NPU vendors.
const VENDOR_INTEL: u32 = 0x8086;
const VENDOR_AMD: u32 = 0x1022;
const VENDOR_QUALCOMM: u32 = 0x17CB;

/// `DXCoreAdapterProperty` values, verified from the platform documentation
/// (`ne-dxcore_interface-dxcoreadapterproperty`).
const PROP_INSTANCE_LUID: u32 = 0;
const PROP_DRIVER_DESCRIPTION: u32 = 2;
const PROP_HARDWARE_ID: u32 = 3;
const PROP_IS_HARDWARE: u32 = 11;

// ---------------------------------------------------------------------------
// GUIDs (verified from the compatibility layer's v10.17 `include/dxcore_interface.h`)
// ---------------------------------------------------------------------------

#[repr(C)]
#[derive(Clone, Copy)]
struct Guid {
    data1: u32,
    data2: u16,
    data3: u16,
    data4: [u8; 8],
}

const fn guid(data1: u32, data2: u16, data3: u16, data4: [u8; 8]) -> Guid {
    Guid {
        data1,
        data2,
        data3,
        data4,
    }
}

const IID_IDXCORE_ADAPTER_FACTORY: Guid = guid(
    0x78ee5945,
    0xc36e,
    0x4b13,
    [0xa6, 0x69, 0x00, 0x5d, 0xd1, 0x1c, 0x0f, 0x06],
);
const IID_IDXCORE_ADAPTER_LIST: Guid = guid(
    0x526c7776,
    0x40e9,
    0x459b,
    [0xb7, 0x11, 0xf3, 0x2a, 0xd7, 0x6d, 0xfc, 0x28],
);
const IID_IDXCORE_ADAPTER: Guid = guid(
    0xf0db4c7f,
    0xfe5a,
    0x42a2,
    [0xbd, 0x62, 0xf2, 0xa6, 0xcf, 0x6f, 0xc8, 0x3e],
);
const ATTR_D3D12_GRAPHICS: Guid = guid(
    0x0c9ece4d,
    0x2f6e,
    0x4f01,
    [0x8c, 0x96, 0xe8, 0x9e, 0x33, 0x1b, 0x47, 0xb1],
);
const ATTR_D3D11_GRAPHICS: Guid = guid(
    0x8c47866b,
    0x7583,
    0x450d,
    [0xf0, 0xf0, 0x6b, 0xad, 0xa8, 0x95, 0xaf, 0x4b],
);

/// `DXCoreHardwareID`: PnP hardware ID parts (all `uint32_t`).
#[repr(C)]
#[derive(Clone, Copy, Default)]
struct DxCoreHardwareId {
    vendor_id: u32,
    device_id: u32,
    sub_sys_id: u32,
    revision: u32,
}

/// Windows LUID: `{ LowPart: u32, HighPart: i32 }`.
#[repr(C)]
#[derive(Clone, Copy, Default, PartialEq, Eq)]
struct Luid {
    low_part: u32,
    high_part: i32,
}

// ---------------------------------------------------------------------------
// Kernel32 imports
// ---------------------------------------------------------------------------

unsafe extern "system" {
    fn LoadLibraryW(name: *const u16) -> isize;
    fn LoadLibraryExW(name: *const u16, file: *mut c_void, flags: u32) -> isize;
    fn GetProcAddress(module: isize, name: *const u8) -> *mut c_void;
    fn FreeLibrary(module: isize) -> i32;
}

const LOAD_LIBRARY_SEARCH_SYSTEM32: u32 = 0x0000_0800;

fn wide(s: &str) -> Vec<u16> {
    OsStr::new(s)
        .encode_wide()
        .chain(std::iter::once(0))
        .collect()
}

/// Load a DLL by name. `system32` restricts the search to System32
/// (avoids DLL planting for driver DLLs that live there).
fn dll_loadable(name: &str, system32: bool) -> bool {
    let w = wide(name);
    unsafe {
        let handle = if system32 {
            LoadLibraryExW(
                w.as_ptr(),
                std::ptr::null_mut(),
                LOAD_LIBRARY_SEARCH_SYSTEM32,
            )
        } else {
            LoadLibraryW(w.as_ptr())
        };
        if handle == 0 {
            return false;
        }
        FreeLibrary(handle);
        true
    }
}

// ---------------------------------------------------------------------------
// Minimal COM wrappers (IUnknown + the three DXCore interfaces)
// ---------------------------------------------------------------------------

type QueryInterfaceFn =
    unsafe extern "system" fn(*mut c_void, *const Guid, *mut *mut c_void) -> HResult;
type AddRefFn = unsafe extern "system" fn(*mut c_void) -> u32;
type ReleaseFn = unsafe extern "system" fn(*mut c_void) -> u32;

#[repr(C)]
#[allow(dead_code)] // FFI vtable layout: unused slots must still be present.
struct IUnknownVtbl {
    query_interface: QueryInterfaceFn,
    add_ref: AddRefFn,
    release: ReleaseFn,
}

#[repr(C)]
#[allow(dead_code)] // FFI vtable layout: unused slots must still be present.
struct AdapterFactoryVtbl {
    base: IUnknownVtbl,
    create_adapter_list: unsafe extern "system" fn(
        *mut c_void,
        u32,
        *const Guid,
        *const Guid,
        *mut *mut c_void,
    ) -> HResult,
}

#[repr(C)]
#[allow(dead_code)] // FFI vtable layout: unused slots must still be present.
struct AdapterListVtbl {
    base: IUnknownVtbl,
    get_adapter_count: unsafe extern "system" fn(*mut c_void) -> u32,
    get_adapter:
        unsafe extern "system" fn(*mut c_void, u32, *const Guid, *mut *mut c_void) -> HResult,
}

#[repr(C)]
#[allow(dead_code)] // FFI vtable layout: unused slots must still be present.
struct AdapterVtbl {
    base: IUnknownVtbl,
    /// `STDMETHOD_(bool, IsValid)`: returns bool directly, not HRESULT.
    is_valid: unsafe extern "system" fn(*mut c_void) -> bool,
    is_property_supported: unsafe extern "system" fn(*mut c_void, u32, *mut bool) -> HResult,
    get_property: unsafe extern "system" fn(*mut c_void, u32, usize, *mut c_void) -> HResult,
    get_property_size: unsafe extern "system" fn(*mut c_void, u32, *mut usize) -> HResult,
    is_attribute_supported:
        unsafe extern "system" fn(*mut c_void, *const Guid, *mut bool) -> HResult,
}

/// RAII wrapper: releases the COM interface on drop.
struct Com<T> {
    ptr: *mut T,
}

impl<T> Com<T> {
    fn vtbl(&self) -> *const IUnknownVtbl {
        unsafe { *(self.ptr as *const *const IUnknownVtbl) }
    }

    fn release(&mut self) {
        if !self.ptr.is_null() {
            unsafe {
                ((*self.vtbl()).release)(self.ptr as *mut c_void);
            }
            self.ptr = std::ptr::null_mut();
        }
    }
}

impl<T> Drop for Com<T> {
    fn drop(&mut self) {
        self.release();
    }
}

type Factory = Com<AdapterFactoryVtbl>;
type AdapterList = Com<AdapterListVtbl>;
type Adapter = Com<AdapterVtbl>;

impl Factory {
    fn create_adapter_list(&self, attributes: &[Guid]) -> Option<AdapterList> {
        let vtbl = unsafe { *(self.ptr as *const *const AdapterFactoryVtbl) };
        let mut list: *mut c_void = std::ptr::null_mut();
        let hr = unsafe {
            ((*vtbl).create_adapter_list)(
                self.ptr as *mut c_void,
                attributes.len() as u32,
                attributes.as_ptr(),
                &IID_IDXCORE_ADAPTER_LIST,
                &mut list,
            )
        };
        if hr != S_OK || list.is_null() {
            return None;
        }
        Some(AdapterList {
            ptr: list as *mut AdapterListVtbl,
        })
    }
}

impl AdapterList {
    fn adapter_count(&self) -> u32 {
        let vtbl = unsafe { *(self.ptr as *const *const AdapterListVtbl) };
        unsafe { ((*vtbl).get_adapter_count)(self.ptr as *mut c_void) }
    }

    fn adapter(&self, index: u32) -> Option<Adapter> {
        let vtbl = unsafe { *(self.ptr as *const *const AdapterListVtbl) };
        let mut adapter: *mut c_void = std::ptr::null_mut();
        let hr = unsafe {
            ((*vtbl).get_adapter)(
                self.ptr as *mut c_void,
                index,
                &IID_IDXCORE_ADAPTER,
                &mut adapter,
            )
        };
        if hr != S_OK || adapter.is_null() {
            return None;
        }
        Some(Adapter {
            ptr: adapter as *mut AdapterVtbl,
        })
    }
}

impl Adapter {
    fn get_property(&self, property: u32, buf: &mut [u8]) -> bool {
        let vtbl = unsafe { *(self.ptr as *const *const AdapterVtbl) };
        let hr = unsafe {
            ((*vtbl).get_property)(
                self.ptr as *mut c_void,
                property,
                buf.len(),
                buf.as_mut_ptr() as *mut c_void,
            )
        };
        hr == S_OK
    }

    fn get_property_size(&self, property: u32) -> Option<usize> {
        let vtbl = unsafe { *(self.ptr as *const *const AdapterVtbl) };
        let mut size: usize = 0;
        let hr =
            unsafe { ((*vtbl).get_property_size)(self.ptr as *mut c_void, property, &mut size) };
        if hr == S_OK && size > 0 {
            Some(size)
        } else {
            None
        }
    }

    fn is_attribute_supported(&self, attribute: &Guid) -> bool {
        let vtbl = unsafe { *(self.ptr as *const *const AdapterVtbl) };
        let mut supported = false;
        let hr = unsafe {
            ((*vtbl).is_attribute_supported)(self.ptr as *mut c_void, attribute, &mut supported)
        };
        hr == S_OK && supported
    }

    fn bool_property(&self, property: u32) -> Option<bool> {
        let mut buf = [0u8; 1];
        if self.get_property(property, &mut buf) {
            Some(buf[0] != 0)
        } else {
            None
        }
    }

    fn luid(&self) -> Option<Luid> {
        let mut luid = Luid::default();
        let buf = unsafe {
            std::slice::from_raw_parts_mut(
                &mut luid as *mut Luid as *mut u8,
                std::mem::size_of::<Luid>(),
            )
        };
        if self.get_property(PROP_INSTANCE_LUID, buf) {
            Some(luid)
        } else {
            None
        }
    }

    fn hardware_id(&self) -> Option<DxCoreHardwareId> {
        let mut id = DxCoreHardwareId::default();
        let buf = unsafe {
            std::slice::from_raw_parts_mut(
                &mut id as *mut DxCoreHardwareId as *mut u8,
                std::mem::size_of::<DxCoreHardwareId>(),
            )
        };
        if self.get_property(PROP_HARDWARE_ID, buf) {
            Some(id)
        } else {
            None
        }
    }

    fn driver_description(&self) -> String {
        let Some(size) = self.get_property_size(PROP_DRIVER_DESCRIPTION) else {
            return String::new();
        };
        // DriverDescription is a NUL-terminated UTF-8 string.
        let mut buf = vec![0u8; size];
        if !self.get_property(PROP_DRIVER_DESCRIPTION, &mut buf) {
            return String::new();
        }
        let end = buf.iter().position(|b| *b == 0).unwrap_or(buf.len());
        String::from_utf8_lossy(&buf[..end]).into_owned()
    }
}

// ---------------------------------------------------------------------------
// Stage 1: DXCore enumeration
// ---------------------------------------------------------------------------

/// A non-graphics hardware adapter from a known NPU vendor.
struct NpuAdapter {
    vendor_id: u32,
    description: String,
}

fn vendor_name(vendor_id: u32) -> &'static str {
    match vendor_id {
        VENDOR_INTEL => "Intel",
        VENDOR_AMD => "AMD",
        VENDOR_QUALCOMM => "Qualcomm",
        _ => "unknown",
    }
}

fn enumerate_npu_adapters() -> Vec<NpuAdapter> {
    let mut out = Vec::new();
    let dxcore = wide("DXCore.dll");
    let factory = unsafe {
        let module = LoadLibraryW(dxcore.as_ptr());
        if module == 0 {
            return out;
        }
        let create_fn = GetProcAddress(module, b"DXCoreCreateAdapterFactory\0".as_ptr());
        if create_fn.is_null() {
            FreeLibrary(module);
            return out;
        }
        type CreateFactory = unsafe extern "system" fn(*const Guid, *mut *mut c_void) -> HResult;
        let create_factory: CreateFactory = std::mem::transmute(create_fn);
        let mut raw: *mut c_void = std::ptr::null_mut();
        let hr = create_factory(&IID_IDXCORE_ADAPTER_FACTORY, &mut raw);
        // Keep the DLL loaded for the lifetime of the factory objects;
        // it is intentionally not freed here (process-lifetime handle).
        let _ = module;
        if hr != S_OK || raw.is_null() {
            return out;
        }
        Factory {
            ptr: raw as *mut AdapterFactoryVtbl,
        }
    };
    // Zero attributes = all adapters (documented DXCore behavior); the
    // graphics / vendor filters are applied per adapter below.
    let Some(list) = factory.create_adapter_list(&[]) else {
        return out;
    };
    let count = list.adapter_count();
    let mut seen_luids: Vec<Luid> = Vec::new();
    for i in 0..count {
        let Some(adapter) = list.adapter(i) else {
            continue;
        };
        // Dedup by LUID (one physical adapter can appear more than once).
        if let Some(luid) = adapter.luid() {
            if seen_luids.contains(&luid) {
                continue;
            }
            seen_luids.push(luid);
        }
        if adapter.bool_property(PROP_IS_HARDWARE) != Some(true) {
            continue;
        }
        // Filter out graphics adapters.
        if adapter.is_attribute_supported(&ATTR_D3D12_GRAPHICS)
            || adapter.is_attribute_supported(&ATTR_D3D11_GRAPHICS)
        {
            continue;
        }
        let Some(hw) = adapter.hardware_id() else {
            continue;
        };
        if !matches!(hw.vendor_id, VENDOR_INTEL | VENDOR_AMD | VENDOR_QUALCOMM) {
            continue;
        }
        out.push(NpuAdapter {
            vendor_id: hw.vendor_id,
            description: adapter.driver_description(),
        });
    }
    out
}

// ---------------------------------------------------------------------------
// Stage 2: runtime DLL probes
// ---------------------------------------------------------------------------

struct NpuRuntimes {
    directml: bool,
    openvino_npu: bool,
    qnn_htp: bool,
    qnn_htp_prepare: bool,
}

fn probe_runtimes() -> NpuRuntimes {
    let directml = dll_loadable("DirectML.dll", true);
    let ze_loader = dll_loadable("ze_loader.dll", true);
    let openvino_core =
        dll_loadable("openvino_c.dll", false) || dll_loadable("openvino.dll", false);
    let openvino_plugin = dll_loadable("openvino_intel_npu_plugin.dll", false);
    NpuRuntimes {
        directml,
        openvino_npu: ze_loader && openvino_core && openvino_plugin,
        qnn_htp: dll_loadable("QnnHtp.dll", true),
        qnn_htp_prepare: dll_loadable("QnnHtpPrepare.dll", true),
    }
}

/// Two-stage Windows NPU probe. See the module docs for the exact
/// procedure and the one documented deviation (attribute GUIDs).
pub fn detect_npu_windows() -> (Option<NpuKind>, Vec<String>) {
    let adapters = enumerate_npu_adapters();
    if adapters.is_empty() {
        return (None, Vec::new());
    }
    let runtimes = probe_runtimes();
    let mut diagnostics = Vec::new();
    let has_vendor = |v: u32| adapters.iter().any(|a| a.vendor_id == v);
    // Prefer the vendor-native runtime; DirectML is the generic fallback.
    if has_vendor(VENDOR_QUALCOMM) && runtimes.qnn_htp {
        if !runtimes.qnn_htp_prepare {
            diagnostics.push(
                "QnnHtp.dll is present but QnnHtpPrepare.dll was not found; \
                 online graph prep is unavailable"
                    .to_string(),
            );
        }
        return (Some(NpuKind::QualcommQnn), diagnostics);
    }
    if has_vendor(VENDOR_INTEL) && runtimes.openvino_npu {
        return (Some(NpuKind::IntelOpenVino), diagnostics);
    }
    if runtimes.directml {
        diagnostics.push(
            "DirectML NPU execution requires Windows 11 24H2+ and DirectML \
             >= 1.15.2; this probe checks presence only, not the version"
                .to_string(),
        );
        return (Some(NpuKind::WindowsDirectMl), diagnostics);
    }
    for adapter in &adapters {
        diagnostics.push(format!(
            "NPU hardware found ({}: {}) but no NPU runtime DLL \
             (DirectML / OpenVINO / QNN) is loadable",
            vendor_name(adapter.vendor_id),
            adapter.description
        ));
    }
    (None, diagnostics)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn com_struct_layouts() {
        // GUIDs, LUIDs and the hardware-ID struct must match the C ABI
        // exactly; a size mismatch means the FFI reads garbage.
        assert_eq!(std::mem::size_of::<Guid>(), 16);
        assert_eq!(std::mem::size_of::<Luid>(), 8);
        assert_eq!(std::mem::size_of::<DxCoreHardwareId>(), 16);
    }

    #[test]
    fn vendor_names() {
        assert_eq!(vendor_name(VENDOR_INTEL), "Intel");
        assert_eq!(vendor_name(VENDOR_AMD), "AMD");
        assert_eq!(vendor_name(VENDOR_QUALCOMM), "Qualcomm");
        assert_eq!(vendor_name(0x10de), "unknown");
    }
}
