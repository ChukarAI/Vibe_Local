//! Inference types: `core/src/types/inference/`.
//!
//! Sources: `inferenceEntity.ts`, `inferenceInterface.ts`,
//! `inferenceEvent.ts`.

use serde::{Deserialize, Serialize};

use crate::message::{MessageRequest, ThreadMessage};

/// The role of the author of this message.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum ChatCompletionRole {
    #[serde(rename = "system")]
    System,
    #[serde(rename = "assistant")]
    Assistant,
    #[serde(rename = "user")]
    User,
    #[serde(rename = "tool")]
    Tool,
}

/// The `MessageRequest` type defines the shape of a new message request object.
/// @data_transfer_object
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct ChatCompletionMessage {
    /// The contents of the message.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub content: Option<ChatCompletionMessageContent>,
    /// The role of the author of this message.
    pub role: ChatCompletionRole,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub r#type: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub output: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub tool_call_id: Option<String>,
}

/// The content of a chat completion message: plain text, or a list of
/// content parts.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(untagged)]
pub enum ChatCompletionMessageContent {
    Text(String),
    Parts(Vec<ChatCompletionMessageContentPart>),
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum ChatCompletionMessageContentType {
    #[serde(rename = "text")]
    Text,
    #[serde(rename = "image_url")]
    Image,
    #[serde(rename = "doc_url")]
    Doc,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct ChatCompletionMessageContentText {
    #[serde(rename = "type")]
    pub content_type: ChatCompletionMessageContentType,
    pub text: String,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct ChatCompletionMessageContentImage {
    #[serde(rename = "type")]
    pub content_type: ChatCompletionMessageContentType,
    pub image_url: ImageUrl,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct ChatCompletionMessageContentDoc {
    #[serde(rename = "type")]
    pub content_type: ChatCompletionMessageContentType,
    pub doc_url: DocUrl,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct ImageUrl {
    pub url: String,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct DocUrl {
    pub url: String,
}

/// One element of the array form of `ChatCompletionMessageContent`.
///
/// The original declares the array form as
/// `(ChatCompletionMessageContentText & ChatCompletionMessageContentImage &
/// ChatCompletionMessageContentDoc)[]` (`inferenceEntity.ts`) — an
/// intersection, so strictly every element must carry `type`, `text`,
/// `image_url` AND `doc_url` at once. Worse, the three `type` fields
/// intersect to `never` (`'text' & 'image_url' & 'doc_url'`), so in strict
/// TypeScript the array form is uninhabited: no value satisfies it. This
/// is almost certainly an upstream bug — a union (`|`) was meant — but the
/// port keeps the declared shape, bugs included: all four fields are
/// required here, and only the impossible `type` field is relaxed to the
/// plain `ChatCompletionMessageContentType` enum, since no value could
/// otherwise be constructed at all.
///
/// Consequence: a single-modality part such as
/// `{"type": "text", "text": "hi"}` does NOT parse as a part today (see the
/// `single_modality_part_does_not_parse_yet` test, which pins this). The
/// fix — port the array form as a union of the three part structs — is a
/// behaviour change that needs the user's yes first. Nothing in the
/// reference constructs the array form at all (zero usages outside its
/// definition), so no real payload contradicts the literal reading.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
pub struct ChatCompletionMessageContentPart {
    #[serde(rename = "type")]
    pub content_type: ChatCompletionMessageContentType,
    pub text: String,
    pub image_url: ImageUrl,
    pub doc_url: DocUrl,
}

/// The `EventName` enumeration contains the names of all the available events in the Atomic Chat platform.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
pub enum InferenceEvent {
    /// The `OnInferenceStopped` event is emitted when a inference is stopped.
    #[serde(rename = "OnInferenceStopped")]
    OnInferenceStopped,
}

/// Inference extension. Start, stop and inference models.
///
/// This is the contract the inference extension implements; the Rust engine
/// is a consumer of `MessageRequest` / producer of `ThreadMessage`, not an
/// implementor of this trait.
///
/// The method is written as `fn ... -> impl Future` rather than `async fn`
/// so the returned future carries an explicit `Send` bound (plain
/// `async fn` in a public trait trips `async_fn_in_trait`).
pub trait InferenceInterface {
    /// Processes an inference request.
    fn inference(
        &mut self,
        data: MessageRequest,
    ) -> impl std::future::Future<Output = Result<ThreadMessage, String>> + Send;
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn chat_completion_role_wire_values_match_typescript() {
        for (variant, wire) in [
            (ChatCompletionRole::System, "system"),
            (ChatCompletionRole::Assistant, "assistant"),
            (ChatCompletionRole::User, "user"),
            (ChatCompletionRole::Tool, "tool"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<ChatCompletionRole>(json!(wire)).unwrap(),
                variant
            );
        }
    }

    #[test]
    fn chat_completion_message_content_type_wire_values_match_typescript() {
        for (variant, wire) in [
            (ChatCompletionMessageContentType::Text, "text"),
            (ChatCompletionMessageContentType::Image, "image_url"),
            (ChatCompletionMessageContentType::Doc, "doc_url"),
        ] {
            assert_eq!(serde_json::to_value(variant).unwrap(), wire);
            assert_eq!(
                serde_json::from_value::<ChatCompletionMessageContentType>(json!(wire)).unwrap(),
                variant
            );
        }
    }

    #[test]
    fn inference_event_wire_values_match_typescript_and_node_oracle() {
        // inferenceEvent.test.ts asserts OnInferenceStopped; the value was
        // also confirmed by executing the scratch copy under Node.
        assert_eq!(
            serde_json::to_value(InferenceEvent::OnInferenceStopped).unwrap(),
            "OnInferenceStopped"
        );
        assert_eq!(
            serde_json::from_value::<InferenceEvent>(json!("OnInferenceStopped")).unwrap(),
            InferenceEvent::OnInferenceStopped
        );
    }

    #[test]
    fn chat_completion_message_with_string_content() {
        // The reference's own inferenceEntity.test.ts case: string content
        // with the system role.
        let json = json!({"content": "Hello, world!", "role": "system"});
        let parsed: ChatCompletionMessage = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(
            parsed.content,
            Some(ChatCompletionMessageContent::Text(
                "Hello, world!".to_string()
            ))
        );
        assert_eq!(parsed.role, ChatCompletionRole::System);
        let back = serde_json::to_value(&parsed).unwrap();
        assert_eq!(back, json, "round-trip changed the JSON");
    }

    #[test]
    fn chat_completion_message_with_tool_call() {
        let json = json!({
            "role": "assistant",
            "type": "tool_call",
            "output": "{\"temp_c\": 21}",
            "tool_call_id": "call_1"
        });
        let parsed: ChatCompletionMessage = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(parsed.content, None);
        assert_eq!(parsed.output.as_deref(), Some("{\"temp_c\": 21}"));
        let back = serde_json::to_value(&parsed).unwrap();
        assert_eq!(back, json, "round-trip changed the JSON");
    }

    #[test]
    fn chat_completion_message_content_part_round_trips() {
        // The literal intersection form: all four fields present.
        let json = json!([
            {"type": "text", "text": "Look at this",
             "image_url": {"url": "https://example.invalid/cat.png"},
             "doc_url": {"url": "https://example.invalid/doc.pdf"}}
        ]);
        let parsed: ChatCompletionMessageContent = serde_json::from_value(json.clone()).unwrap();
        assert_eq!(
            parsed,
            ChatCompletionMessageContent::Parts(vec![ChatCompletionMessageContentPart {
                content_type: ChatCompletionMessageContentType::Text,
                text: "Look at this".to_string(),
                image_url: ImageUrl {
                    url: "https://example.invalid/cat.png".to_string(),
                },
                doc_url: DocUrl {
                    url: "https://example.invalid/doc.pdf".to_string(),
                },
            }])
        );
        let back = serde_json::to_value(&parsed).unwrap();
        assert_eq!(back, json, "round-trip changed the JSON");
    }

    #[test]
    fn single_modality_part_does_not_parse_yet() {
        // Pins the known limitation documented on
        // `ChatCompletionMessageContentPart`: the original's intersection
        // type makes a plain `{"type": "text", "text": "hi"}` part
        // unparseable. If the user approves the union fix, this test must
        // change with it — it must not be weakened silently.
        let part = json!({"type": "text", "text": "hi"});
        assert!(serde_json::from_value::<ChatCompletionMessageContent>(json!([part])).is_err());
    }

    #[test]
    fn inference_interface_mock_returns_a_thread_message() {
        struct Stub;

        impl InferenceInterface for Stub {
            async fn inference(&mut self, data: MessageRequest) -> Result<ThreadMessage, String> {
                let prompt = data
                    .messages
                    .as_ref()
                    .and_then(|m| m.first())
                    .and_then(|m| match &m.content {
                        Some(ChatCompletionMessageContent::Text(t)) => Some(t.clone()),
                        _ => None,
                    })
                    .unwrap_or_default();
                Ok(ThreadMessage {
                    id: "msg_1".to_string(),
                    object: "thread.message".to_string(),
                    thread_id: data.thread_id.clone(),
                    assistant_id: data.assistant_id.clone(),
                    attachments: None,
                    role: ChatCompletionRole::Assistant,
                    content: vec![crate::ThreadContent {
                        content_type: crate::ContentType::Text,
                        text: Some(crate::ContentValue {
                            value: format!("echo: {prompt}"),
                            annotations: vec![],
                        }),
                        image_url: None,
                        tool_call_id: None,
                        tool_name: None,
                        input: None,
                        output: None,
                    }],
                    status: crate::MessageStatus::Ready,
                    created_at: 1_765_000_000,
                    completed_at: 1_765_000_001,
                    metadata: None,
                    r#type: None,
                    error_code: None,
                    tool_call_id: None,
                })
            }
        }

        fn block<F: std::future::Future>(f: F) -> F::Output {
            use std::task::{Context, Poll};

            let waker = std::task::Waker::noop();
            let mut cx = Context::from_waker(waker);
            let mut f = Box::pin(f);
            loop {
                match f.as_mut().poll(&mut cx) {
                    Poll::Ready(v) => return v,
                    Poll::Pending => std::thread::yield_now(),
                }
            }
        }

        let mut stub = Stub;
        let request = MessageRequest {
            id: None,
            thread_id: "thread_1".to_string(),
            assistant_id: None,
            attachments: Some(vec![]),
            messages: Some(vec![ChatCompletionMessage {
                content: Some(ChatCompletionMessageContent::Text(
                    "Hello, world!".to_string(),
                )),
                role: ChatCompletionRole::System,
                r#type: None,
                output: None,
                tool_call_id: None,
            }]),
            model: None,
            thread: None,
            tools: None,
            engine: None,
            r#type: None,
        };
        let reply = block(stub.inference(request)).unwrap();
        assert_eq!(reply.role, ChatCompletionRole::Assistant);
        assert_eq!(reply.thread_id, "thread_1");
        assert_eq!(
            reply.content[0].text.as_ref().unwrap().value,
            "echo: Hello, world!"
        );
    }
}
