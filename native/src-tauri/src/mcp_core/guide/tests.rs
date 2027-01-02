use super::*;
#[test]fn parallel_routing_and_relay_policy_are_consistent(){
 assert!(instructions().contains("同轮并行"));assert!(instructions().contains("不另建请求复核"));
 let skill=assistant_skill();assert!(skill.contains("同一轮并行"));assert!(skill.contains("同设备关联"));assert!(skill.contains("不强制添加“米家反馈”前缀"));
 let guide:serde_json::Value=serde_json::from_str(include_str!("../../../../docs/mcp-guide.json")).unwrap();
 assert_eq!(guide["version"],5);assert!(guide["examples"]["get_assistant_task"].get("details").is_none());
 assert!(guide["topics"]["replies"].as_array().unwrap().iter().any(|r|r.as_str().unwrap().contains("宿主决定")));
 let definitions=tools::definitions();let call=definitions.iter().find(|d|d.name=="miot_ask_assistant").unwrap();
 let annotations=serde_json::to_value(&call.annotations).unwrap();
 assert_eq!(annotations["readOnlyHint"],false);assert_eq!(annotations["destructiveHint"],true);assert_eq!(annotations["idempotentHint"],false);assert_eq!(annotations["openWorldHint"],true);
 assert!(call.description.as_ref().unwrap().contains("同轮并行"));
 assert_eq!(guide["examples"]["miot_ask_assistant"]["query"],"关闭客厅灯");
}
#[test]fn resource_pages_and_schema_stay_bounded_and_versioned(){
 assert!(instructions().len()<2048);assert_eq!(tools::definitions().len(),10);
 assert!(resources().iter().any(|r|r.uri==assistant_skill_uri()));assert!(resources().iter().any(|r|r.uri=="mijia://assistant/v1/recovery"));
 assert!(serde_json::to_vec(&tools::definitions()).unwrap().len()<16384);
 assert!(tools::definitions().iter().any(|t|t.name=="list_rooms"));
 assert!(tools::definitions().iter().any(|t|t.name=="get_room_devices"));
 let readable=response::compact(json!({"total":10,"cursor":"next","summary":{"partial":false},"items":[{"home_id":"1","homeName":"家","roomName":"客厅","name":"灯","model":"mock.light","online":true}]}));
 let text=readable.content[0].as_text().unwrap().text.clone();
 assert!(text.contains("设备清单（共 10 台（分页）；本页显示 1 台，在线 1 台，离线 0 台）"));
 assert!(text.contains("还有下一页设备；可用返回的 cursor 继续读取。"));
 assert!(text.contains("家庭：家"));
 assert!(text.contains("✅ 在线  灯 · mock.light"));
 assert_eq!(tools::search("select:get_room_devices")["tools"][0]["name"],"get_room_devices");
 for resource in resources(){let result=resource_result(&resource.uri).unwrap();assert!(!result.contents.is_empty());}
 for topic in topics(){let mut args=json!({"topic":topic});loop{let r=query(&args).unwrap();assert!(serde_json::to_vec(&r).unwrap().len()<=4096);let v=r.structured_content.unwrap();if let Some(c)=v["cursor"].as_str(){args["cursor"]=json!(c);}else{break}}}
 assert!(!instructions().contains("get_usage_guide"));
}
#[test]fn reference_document_is_current(){assert_eq!(include_str!("../../../../docs/MCP_REFERENCE.md").replace("\r\n","\n"),reference_markdown());}
#[test]#[ignore="explicit documentation generation"]fn export_reference(){std::fs::write(std::env::var("MIJIA_MCP_REFERENCE_OUTPUT").unwrap(),reference_markdown()).unwrap();}
