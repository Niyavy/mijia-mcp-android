//! Server-derived, read-only MIoT property selection and result shaping.
//! Clients may only choose property names; siid/piid, readability and units
//! always come from the authenticated device spec resolved on the server.
use crate::models::{DevicePanel, Property};
use serde_json::{json, Value};
use std::collections::HashSet;

pub const MAX_DEVICES: usize = 20;
pub const MAX_PROPERTIES_PER_DEVICE: usize = 40;
pub const MAX_NAMES: usize = 40;
pub const DEFAULT_PROPERTY_LIMIT: usize = 24;
pub const STALE_AFTER_MS: u64 = 90_000;

/// Preferred readable properties for the status view, in display order.
/// Names match the official MIoT spec property identifiers, never client IDs.
pub const PREFERRED_NAMES: &[&str] = &[
    "on",
    "switch",
    "brightness",
    "color-temperature",
    "target-temperature",
    "mode",
    "fan-level",
    "wind-speed",
    "temperature",
    "humidity",
    "illuminance",
    "battery-level",
    "power",
    "voltage",
    "electric-power",
    "energy",
    "pm2.5-density",
    "filter-remaining",
    "door-state",
    "occupancy",
    "current-position",
];

#[derive(Clone, Debug)]
pub struct PropertyRef {
    pub siid: u32,
    pub piid: u32,
    pub name: String,
    pub format: String,
    pub unit: Option<String>,
    pub value_list: Option<Vec<crate::models::ValueLabel>>,
    pub value_range: Option<Vec<f64>>,
}

fn readable(p: &Property) -> bool {
    p.unsupported_reason.is_none() && p.access.iter().any(|a| a == "read")
}

fn as_ref(p: &Property) -> PropertyRef {
    PropertyRef {
        siid: p.siid,
        piid: p.piid,
        name: p.name.clone(),
        format: p.format.clone(),
        unit: p.unit.clone(),
        value_list: p.value_list.clone(),
        value_range: p.value_range.clone(),
    }
}

pub fn readable_properties(panel: &DevicePanel) -> Vec<&Property> {
    panel
        .services
        .iter()
        .flat_map(|s| &s.properties)
        .filter(|p| readable(p))
        .collect()
}

fn push_unique(
    chosen: &mut Vec<PropertyRef>,
    seen: &mut HashSet<(u32, u32)>,
    p: &Property,
) {
    if seen.insert((p.siid, p.piid)) && chosen.len() < MAX_PROPERTIES_PER_DEVICE {
        chosen.push(as_ref(p));
    }
}

/// Resolve requested property names against the server spec. Unknown or
/// write-only names never enter read_params; they are reported as unsupported.
pub fn select_readable(
    panel: &DevicePanel,
    requested: Option<&[String]>,
) -> (Vec<PropertyRef>, Vec<String>) {
    let available = readable_properties(panel);
    let mut unsupported = Vec::new();
    let mut chosen: Vec<PropertyRef> = Vec::new();
    let mut seen = HashSet::new();
    match requested {
        Some(names) => {
            for name in names.iter().take(MAX_NAMES) {
                if let Some(p) = available.iter().find(|p| p.name == *name) {
                    push_unique(&mut chosen, &mut seen, p);
                } else {
                    unsupported.push(name.clone());
                }
            }
        }
        None => {
            for name in PREFERRED_NAMES {
                for p in available.iter().filter(|p| p.name == *name) {
                    push_unique(&mut chosen, &mut seen, p);
                }
                if chosen.len() >= DEFAULT_PROPERTY_LIMIT {
                    break;
                }
            }
            if chosen.len() < DEFAULT_PROPERTY_LIMIT {
                for p in available {
                    push_unique(&mut chosen, &mut seen, p);
                    if chosen.len() >= DEFAULT_PROPERTY_LIMIT {
                        break;
                    }
                }
            }
        }
    }
    (chosen, unsupported)
}

pub fn read_params(did: &str, properties: &[PropertyRef]) -> Vec<Value> {
    properties
        .iter()
        .map(|p| json!({"did": did, "siid": p.siid, "piid": p.piid}))
        .collect()
}

pub fn is_stale(read_at_ms: Option<u64>, now_ms: u64) -> bool {
    read_at_ms.is_none_or(|at| now_ms.saturating_sub(at) > STALE_AFTER_MS)
}

/// Validate the requested home and device membership against the authenticated
/// account directory. Never degrades to guessing when a check fails.
pub fn validate_scope(
    home_id: &str,
    dids: &[String],
    allowed_homes: &[String],
    allowed_dids: &HashSet<String>,
) -> std::result::Result<(), (&'static str, &'static str)> {
    if home_id.is_empty() || !allowed_homes.iter().any(|id| id == home_id) {
        return Err(("homeDenied", "该家庭未勾选或不可访问。"));
    }
    if dids.is_empty() || dids.len() > MAX_DEVICES {
        return Err(("invalidArguments", "请求设备数量超出上限。"));
    }
    if dids.iter().any(|did| !allowed_dids.contains(did)) {
        return Err(("didDenied", "请求设备不属于当前已认证家庭。"));
    }
    Ok(())
}

fn typed_value(value: &Value) -> Option<Value> {
    if value.is_boolean() || value.is_number() || value.is_string() {
        Some(value.clone())
    } else {
        None
    }
}

fn find_row<'a>(rows: &'a [Value], did: &str, siid: u32, piid: u32) -> Option<&'a Value> {
    rows.iter().find(|row| {
        crate::models::id(&row["did"]) == did
            && row["siid"].as_u64() == Some(siid as u64)
            && row["piid"].as_u64() == Some(piid as u64)
    })
}

fn property_meta(p: &PropertyRef) -> Value {
    let mut v = json!({
        "name": p.name,
        "siid": p.siid,
        "piid": p.piid,
        "format": p.format
    });
    if let Some(unit) = &p.unit {
        v["unit"] = json!(unit);
    }
    if let Some(list) = &p.value_list {
        v["valueList"] = json!(list);
    }
    if let Some(range) = &p.value_range {
        v["valueRange"] = json!(range);
    }
    v
}

fn shaped_property(p: &PropertyRef, status: &str, value: Option<Value>, code: Option<i64>, read_at_ms: Option<u64>) -> Value {
    let mut item = property_meta(p);
    item["status"] = json!(status);
    if let Some(v) = value {
        item["value"] = v;
    }
    if let Some(c) = code {
        item["code"] = json!(c);
    }
    if let Some(at) = read_at_ms {
        item["readAtMs"] = json!(at);
    }
    item
}

pub fn device_result(
    panel: &DevicePanel,
    properties: &[PropertyRef],
    unsupported: &[String],
    rows: Option<&[Value]>,
    online: bool,
    read_error: Option<&str>,
    read_at_ms: Option<u64>,
) -> Value {
    let did = panel.control_did().to_owned();
    let mut items = Vec::new();
    for name in unsupported {
        items.push(json!({"name": name, "status": "unsupported"}));
    }
    for p in properties {
        if !online {
            items.push(shaped_property(p, "offline", None, None, None));
            continue;
        }
        if let Some(err) = read_error {
            let mut item = shaped_property(p, "error", None, None, read_at_ms);
            item["reason"] = json!(err);
            items.push(item);
            continue;
        }
        match rows.and_then(|r| find_row(r, &did, p.siid, p.piid)) {
            None => items.push(shaped_property(p, "unavailable", None, None, read_at_ms)),
            Some(row) => match row["code"].as_i64() {
                Some(0) => match row.get("value").and_then(typed_value) {
                    Some(v) => items.push(shaped_property(p, "ok", Some(v), Some(0), read_at_ms)),
                    None => items.push(shaped_property(p, "unsupported", None, Some(0), read_at_ms)),
                },
                code => items.push(shaped_property(p, "error", None, code, read_at_ms)),
            },
        }
    }
    let status = if !online {
        "offline"
    } else if read_error.is_some() {
        "error"
    } else if items.iter().any(|i| i["status"] == "ok")
        && items.iter().any(|i| matches!(i["status"].as_str(), Some("unavailable" | "error")))
    {
        "partial"
    } else if items.iter().all(|i| i["status"] == "unsupported") {
        "unsupported"
    } else if items.is_empty() {
        "unsupported"
    } else {
        "ok"
    };
    let mut result = json!({
        "did": did,
        "model": panel.model,
        "online": online,
        "status": status,
        "properties": items
    });
    if let Some(at) = read_at_ms {
        result["readAtMs"] = json!(at);
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::{Property, Service};

    fn prop(siid: u32, piid: u32, name: &str, format: &str, access: &[&str]) -> Property {
        Property {
            siid,
            piid,
            name: name.into(),
            description: String::new(),
            format: format.into(),
            access: access.iter().map(|s| (*s).to_string()).collect(),
            unit: (format == "float").then(|| "℃".to_string()),
            value: None,
            code: None,
            last_reported: None,
            value_list: None,
            value_range: None,
            unsupported_reason: None,
        }
    }

    fn panel(props: Vec<Property>) -> DevicePanel {
        DevicePanel {
            did: "did-1".into(),
            model: "fixture.light".into(),
            spec_type: None,
            services: vec![Service {
                siid: 2,
                name: "light".into(),
                description: String::new(),
                properties: props,
                actions: vec![],
                events: vec![],
            }],
            capabilities: None,
            unsupported_reason: None,
            route_did: None,
            washer_runtime: None,
            washer_drums: vec![],
            purifier: None,
            dispenser: None,
        }
    }

    fn fixture() -> DevicePanel {
        panel(vec![
            prop(2, 1, "on", "bool", &["read", "write"]),
            prop(2, 2, "brightness", "uint8", &["read", "write"]),
            prop(2, 3, "write-only", "bool", &["write"]),
            prop(2, 4, "broken", "float", &["read"]),
        ])
    }

    #[test]
    fn spec_derives_readable_set_and_rejects_unreadable_names() {
        let mut p = fixture();
        p.services[0].properties[3].unsupported_reason = Some("unsupported".into());
        let (refs, unsupported) = select_readable(&p, Some(&[
            "on".into(), "write-only".into(), "broken".into(), "unknown".into(), "brightness".into()
        ]));
        assert_eq!(unsupported, vec!["write-only", "broken", "unknown"]);
        assert_eq!(refs.len(), 2);
        assert_eq!(read_params("did-1", &refs), vec![
            json!({"did":"did-1","siid":2,"piid":1}),
            json!({"did":"did-1","siid":2,"piid":2})
        ]);
    }

    #[test]
    fn false_and_zero_are_preserved_and_partial_failures_are_distinct() {
        let (refs, _) = select_readable(&fixture(), Some(&["on".into(), "brightness".into()]));
        let rows = vec![json!({"did":"did-1","siid":2,"piid":1,"code":0,"value":false})];
        let result = device_result(&fixture(), &refs, &[], Some(&rows), true, None, Some(1000));
        assert_eq!(result["status"], "partial");
        assert_eq!(result["properties"][0]["status"], "ok");
        assert_eq!(result["properties"][0]["value"], json!(false));
        assert_eq!(result["properties"][1]["status"], "unavailable");
        assert!(result["properties"][1].get("value").is_none());
        let zero_rows = vec![
            json!({"did":"did-1","siid":2,"piid":1,"code":0,"value":false}),
            json!({"did":"did-1","siid":2,"piid":2,"code":0,"value":0}),
        ];
        let result = device_result(&fixture(), &refs, &[], Some(&zero_rows), true, None, Some(1000));
        assert_eq!(result["properties"][1]["value"], json!(0));
        assert_eq!(result["status"], "ok");
        let bad_rows = vec![
            json!({"did":"did-1","siid":2,"piid":1,"code":0,"value":true}),
            json!({"did":"did-1","siid":2,"piid":2,"code":-704002001}),
        ];
        let result = device_result(&fixture(), &refs, &[], Some(&bad_rows), true, None, Some(1000));
        assert_eq!(result["properties"][1]["status"], "error");
        assert_eq!(result["properties"][1]["code"], json!(-704002001));
    }

    #[test]
    fn offline_and_read_error_never_become_false_or_zero() {
        let (refs, _) = select_readable(&fixture(), None);
        let offline = device_result(&fixture(), &refs, &[], None, false, None, None);
        assert_eq!(offline["status"], "offline");
        assert_eq!(offline["properties"][0]["status"], "offline");
        assert!(offline["properties"][0].get("value").is_none());
        let failed = device_result(&fixture(), &refs, &[], None, true, Some("timeout"), None);
        assert_eq!(failed["status"], "error");
        assert!(failed["properties"][0].get("value").is_none());
    }

    #[test]
    fn limits_and_staleness_are_explicit() {
        assert!(MAX_DEVICES <= 20 && MAX_PROPERTIES_PER_DEVICE <= 40 && MAX_NAMES <= 40);
        assert!(!is_stale(Some(9000), 10_000));
        assert!(is_stale(Some(1000), 10_000 + STALE_AFTER_MS));
        assert!(is_stale(None, 10_000));
        let many = (0..100).map(|i| prop(2, i + 1, &format!("p{i}"), "bool", &["read"])).collect();
        let (refs, _) = select_readable(&panel(many), None);
        assert_eq!(refs.len(), DEFAULT_PROPERTY_LIMIT);
        let requested = (0..100).map(|i| format!("p{i}")).collect::<Vec<_>>();
        let (refs, _) = select_readable(&panel((0..100).map(|i| prop(2, i + 1, &format!("p{i}"), "bool", &["read"])).collect()), Some(&requested));
        assert_eq!(refs.len(), MAX_PROPERTIES_PER_DEVICE);
    }

    #[test]
    fn default_selection_prefers_status_fields() {
        let p = panel(vec![
            prop(2, 1, "temperature", "float", &["read"]),
            prop(2, 2, "on", "bool", &["read"]),
            prop(2, 3, "other", "string", &["read"]),
        ]);
        let (refs, _) = select_readable(&p, None);
        assert_eq!(refs[0].name, "on");
        assert_eq!(refs[1].name, "temperature");
        assert_eq!(read_params(&p.did, &refs)[0]["siid"], json!(2));
    }

    #[test]
    fn scope_check_rejects_unknown_home_and_foreign_dids() {
        let homes = vec!["1".to_string(), "2".to_string()];
        let mut allowed = HashSet::new();
        allowed.insert("did-a".to_string());
        assert_eq!(validate_scope("1", &["did-a".into()], &homes, &allowed), Ok(()));
        assert_eq!(validate_scope("9", &["did-a".into()], &homes, &allowed).unwrap_err().0, "homeDenied");
        assert_eq!(validate_scope("1", &["did-b".into()], &homes, &allowed).unwrap_err().0, "didDenied");
        let too_many: Vec<String> = (0..21).map(|i| format!("did-{i}")).collect();
        assert_eq!(validate_scope("1", &too_many, &homes, &allowed).unwrap_err().0, "invalidArguments");
    }

    #[test]
    fn tool_schema_rejects_client_supplied_ids_permissions_and_tokens() {
        for extra in [
            ("siid", json!(2)),
            ("piid", json!(1)),
            ("access", json!(["read"])),
            ("token", json!("x")),
            ("datasource", json!(2)),
        ] {
            let mut args = json!({"home_id":"1","dids":["did-a"]});
            args[extra.0] = extra.1;
            assert!(crate::mcp_core::tools::validate_arguments("miot_read_properties", &args).is_err());
        }
        let valid = json!({"home_id":"1","dids":["did-a"],"names":["on"]});
        assert!(crate::mcp_core::tools::validate_arguments("miot_read_properties", &valid).is_ok());
        let too_many = json!({"home_id":"1","dids":(0..21).map(|i|format!("d{i}")).collect::<Vec<_>>()});
        assert!(crate::mcp_core::tools::validate_arguments("miot_read_properties", &too_many).is_err());
    }
}
