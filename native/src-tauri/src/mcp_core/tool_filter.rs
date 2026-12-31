//! 本机工具开关：App 通过 MIJIA_DISABLED_TOOLS（逗号分隔）下发停用列表。
//! 停用工具不出现在 tools/list 与 tools_search 结果中，直接调用返回 toolDisabled。

use std::collections::HashSet;
use std::sync::OnceLock;

static DISABLED: OnceLock<HashSet<String>> = OnceLock::new();

pub fn disabled() -> &'static HashSet<String> {
    DISABLED.get_or_init(|| {
        std::env::var("MIJIA_DISABLED_TOOLS")
            .unwrap_or_default()
            .split(|c: char| c == ',' || c == ';' || c.is_whitespace())
            .filter(|s| !s.is_empty())
            .map(|s| s.to_owned())
            .collect()
    })
}

pub fn is_disabled(name: &str) -> bool {
    disabled().contains(name)
}

pub fn filter_definitions(tools: Vec<rmcp::model::Tool>) -> Vec<rmcp::model::Tool> {
    if disabled().is_empty() {
        return tools;
    }
    tools
        .into_iter()
        .filter(|tool| !is_disabled(tool.name.as_ref()))
        .collect()
}

pub fn retain_search(value: &mut serde_json::Value) {
    if disabled().is_empty() {
        return;
    }
    if let Some(list) = value.get_mut("tools").and_then(|v| v.as_array_mut()) {
        list.retain(|tool| {
            tool.get("name")
                .and_then(|v| v.as_str())
                .map(|name| !is_disabled(name))
                .unwrap_or(true)
        });
    }
}
