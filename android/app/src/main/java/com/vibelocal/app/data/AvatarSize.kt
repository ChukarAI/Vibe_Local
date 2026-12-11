package com.vibelocal.app.data

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vibelocal.app.R

/**
 * Size of the assistant avatar (our yellow-bird mark) shown next to
 * assistant messages. HIDDEN removes it entirely. Stored as the enum
 * name in [AppPrefs.avatarSize]; unknown stored values fall back to
 * MEDIUM.
 */
enum class AvatarSize(val sizeDp: Dp, val labelRes: Int) {
    SMALL(24.dp, R.string.avatar_size_small),
    MEDIUM(32.dp, R.string.avatar_size_medium),
    LARGE(40.dp, R.string.avatar_size_large),
    EXTRA_LARGE(48.dp, R.string.avatar_size_extra_large),
    HIDDEN(0.dp, R.string.avatar_size_hidden),
}
