//! Headless entry point for Android.
//!
//! Runs the upstream MiJia cloud-assistant MCP engine without Tauri/Windows:
//!   - MCP Streamable HTTP on 127.0.0.1:<port>/mcp (Bearer protected)
//!   - A loopback-only control API for QR login / assistant authorization
//!
//! Environment:
//!   MIJIA_DATA_DIR       data root (default /data/local/tmp/mijia-headless)
//!   MIJIA_MCP_PORT       MCP port (default 8765)
//!   MIJIA_BIND_ADDR      MCP bind address (default 127.0.0.1:8765; use 0.0.0.0:8765 for LAN)
//!   MIJIA_BEARER_FILE    private file containing the MCP Bearer key
//!   MIJIA_ALLOW_LAN      1/true disables MCP Host/Origin DNS-rebinding checks (needed for LAN)
//!   MIJIA_CONTROL_PORT   control API port (default 8766)
//!   MIJIA_CONTROL_BIND   control API bind address (default 127.0.0.1:8766)
//!   MIJIA_CONTROL_TOKEN_FILE  private file containing the control API token

use std::sync::Arc;

use axum::{
    extract::State,
    http::HeaderMap,
    routing::{get, post},
    Json, Router,
};
use mijia_desktop::{
    app_settings::Store,
    headless::{AppHandle, AppHandle as H},
    headless_keyring,
    mcp::transport::Manager,
    state::AppState,
};

fn data_dir() -> String {
    std::env::var("MIJIA_DATA_DIR").unwrap_or_else(|_| "/data/local/tmp/mijia-headless".into())
}

fn mcp_port() -> u16 {
    std::env::var("MIJIA_MCP_PORT")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(8765)
}

fn control_port() -> u16 {
    std::env::var("MIJIA_CONTROL_PORT")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or(8766)
}

#[derive(Clone)]
struct Ctx {
    state: Arc<AppState>,
    manager: Arc<Manager>,
    control_token: String,
}
fn authorized(headers: &HeaderMap, expected: &str) -> bool {
    !expected.is_empty()
        && headers
            .get("x-mijia-control-token")
            .and_then(|value| value.to_str().ok())
            .is_some_and(|value| value == expected)
}

fn bind_addr() -> String {
    std::env::var("MIJIA_BIND_ADDR")
        .unwrap_or_else(|_| format!("127.0.0.1:{}", mcp_port()))
}

async fn status(State(ctx): State<Ctx>, headers: HeaderMap) -> Json<serde_json::Value> {
    if !authorized(&headers, &ctx.control_token) {
        return Json(serde_json::json!({ "error": "unauthorized" }));
    }
    let session = ctx.state.session().await;
    let assistant = ctx.state.assistant_status(false).await;
    let session = match session {
        Ok(v) => serde_json::to_value(v).unwrap_or_default(),
        Err(e) => serde_json::json!({ "error": e.message }),
    };
    let assistant = match assistant {
        Ok(v) => serde_json::to_value(v).unwrap_or_default(),
        Err(e) => serde_json::json!({ "error": e.message }),
    };
    Json(serde_json::json!({
        "mcp": format!("http://{}/mcp", bind_addr()),
        "manager": ctx.manager.status(),
        "session": session,
        "assistant": assistant,
    }))
}

async fn login(State(ctx): State<Ctx>, headers: HeaderMap) -> Json<serde_json::Value> {
    if !authorized(&headers, &ctx.control_token) {
        return Json(serde_json::json!({ "error": "unauthorized" }));
    }
    match ctx.state.start_login("cn".into()).await {
        Ok(qr) => Json(serde_json::json!({
            "attemptId": qr.attempt_id,
            "qrDataUrl": qr.qr_data_url,
            "expiresAt": qr.expires_at,
        })),
        Err(e) => Json(serde_json::json!({ "error": e.kind, "message": e.message })),
    }
}

async fn login_poll(
    State(ctx): State<Ctx>,
    headers: HeaderMap,
    Json(body): Json<serde_json::Value>,
) -> Json<serde_json::Value> {
    if !authorized(&headers, &ctx.control_token) {
        return Json(serde_json::json!({ "error": "unauthorized" }));
    }
    let id = body["attemptId"].as_str().unwrap_or("");
    if id.is_empty() {
        return Json(serde_json::json!({ "error": "missing attemptId" }));
    }
    match ctx.state.poll_login(id.into()).await {
        Ok(v) => Json(serde_json::to_value(v).unwrap_or_default()),
        Err(e) => Json(serde_json::json!({ "error": e.kind, "message": e.message })),
    }
}

async fn assistant_start(State(ctx): State<Ctx>, headers: HeaderMap) -> Json<serde_json::Value> {
    if !authorized(&headers, &ctx.control_token) {
        return Json(serde_json::json!({ "error": "unauthorized" }));
    }
    match ctx.state.start_assistant_authorization().await {
        Ok(qr) => Json(serde_json::json!({
            "attemptId": qr.attempt_id,
            "qrDataUrl": qr.qr_data_url,
            "expiresAt": qr.expires_at,
        })),
        Err(e) => Json(serde_json::json!({ "error": e.kind, "message": e.message })),
    }
}

async fn assistant_poll(
    State(ctx): State<Ctx>,
    headers: HeaderMap,
    Json(body): Json<serde_json::Value>,
) -> Json<serde_json::Value> {
    if !authorized(&headers, &ctx.control_token) {
        return Json(serde_json::json!({ "error": "unauthorized" }));
    }
    let id = body["attemptId"].as_str().unwrap_or("");
    if id.is_empty() {
        return Json(serde_json::json!({ "error": "missing attemptId" }));
    }
    match ctx.state.poll_assistant_authorization(id.into()).await {
        Ok(v) => Json(serde_json::to_value(v).unwrap_or_default()),
        Err(e) => Json(serde_json::json!({ "error": e.kind, "message": e.message })),
    }
}

async fn logout(State(ctx): State<Ctx>, headers: HeaderMap) -> Json<serde_json::Value> {
    if !authorized(&headers, &ctx.control_token) {
        return Json(serde_json::json!({ "error": "unauthorized" }));
    }
    match ctx.state.logout().await {
        Ok(()) => Json(serde_json::json!({ "ok": true })),
        Err(e) => Json(serde_json::json!({ "error": e.kind, "message": e.message })),
    }
}

#[tokio::main(flavor = "multi_thread")]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let data = data_dir();
    std::fs::create_dir_all(&data)?;
    std::env::set_var("MIJIA_DATA_DIR", &data);
    std::env::set_var("XDG_DATA_HOME", format!("{data}/xdg"));
    std::env::set_var("XDG_CACHE_HOME", format!("{data}/cache"));

    headless_keyring::install();

    let settings = Arc::new(Store::new()?);
    {
        let mut value = settings.get();
        value.mcp.enabled = true;
        value.mcp.local_port = mcp_port();
        settings.save(value)?;
    }

    let state = Arc::new(AppState::new()?);
    let handle: H = AppHandle::new(state.clone());
    let manager = Manager::new(handle, settings);
    manager.restart().await?;

    let token_path = std::env::var("MIJIA_CONTROL_TOKEN_FILE").unwrap_or_default();
    let control_token = std::fs::read_to_string(token_path)?.trim().to_owned();
    if control_token.len() < 32 {
        return Err("invalid MIJIA_CONTROL_TOKEN_FILE".into());
    }
    let ctx = Ctx { state: state.clone(), manager: manager.clone(), control_token };
    let control = Router::new()
        .route("/status", get(status))
        .route("/login", post(login))
        .route("/login/poll", post(login_poll))
        .route("/assistant/start", post(assistant_start))
        .route("/assistant/poll", post(assistant_poll))
        .route("/logout", post(logout))
        .with_state(ctx);

    let control_bind: std::net::SocketAddr = std::env::var("MIJIA_CONTROL_BIND")
        .ok()
        .and_then(|v| v.parse().ok())
        .unwrap_or_else(|| std::net::SocketAddr::from(([127, 0, 0, 1], control_port())));
    eprintln!(
        "mijia-headless ready: mcp={} control=http://{}/status",
        format!("http://{}/mcp", bind_addr()),
        control_bind
    );
    axum::serve(tokio::net::TcpListener::bind(control_bind).await?, control).await?;
    Ok(())
}
