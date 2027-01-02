#[cfg(feature = "desktop")]
use tauri::{Emitter, AppHandle};
use super::{Engine, Handler};
use crate::{app_settings::Store, error::{AppError, Result}, local_secret};
#[cfg(feature = "headless")]
use crate::headless::AppHandle;
use axum::{
    body::Body,
    extract::DefaultBodyLimit,
    http::{Request, StatusCode},
    middleware::{self, Next},
    response::Response,
    Router,
};
use rmcp::transport::streamable_http_server::{
    session::local::LocalSessionManager, StreamableHttpServerConfig, StreamableHttpService,
};
use serde_json::{json, Value};
use std::{
    net::SocketAddr,
    sync::{Arc, Mutex},
};
use subtle::ConstantTimeEq;
use tokio_util::sync::CancellationToken;

/// 免鉴权是否真正生效：局域网模式下即使收到 MIJIA_NO_AUTH=1 也保留 Bearer 校验。
#[cfg(feature = "headless")]
fn no_auth_effective(no_auth: bool, allow_lan: bool) -> bool {
    no_auth && !allow_lan
}

#[cfg(feature = "headless")]
fn no_auth_requested() -> bool {
    std::env::var("MIJIA_NO_AUTH")
        .map(|v| v == "1" || v.eq_ignore_ascii_case("true"))
        .unwrap_or(false)
}

pub(crate) fn bearer_rejection(supplied:Option<&axum::http::HeaderValue>,expected:&[u8])->Option<Response> {
    #[cfg(feature = "headless")]
    {
        // 免鉴权模式：由 MIJIA_NO_AUTH=1 开启，跳过 Bearer 校验；局域网模式下不生效。
        if no_auth_effective(no_auth_requested(), lan_guard::enabled()) {
            return None;
        }
    }
    if supplied.is_some_and(|value|bool::from(value.as_bytes().ct_eq(expected))){None}
    else{Some(Response::builder().status(StatusCode::UNAUTHORIZED)
        .header("WWW-Authenticate","Bearer realm=\"mijia-desktop\"")
        .body(Body::empty()).unwrap())}
}

/// 局域网（MIJIA_ALLOW_LAN=1）下的 DNS 重绑定防护。
///
/// rmcp 自带的 Host/Origin 白名单只能列出确定的主机名或 `host:port`，而手机在局域网里
/// 的地址随网络变化，因此 LAN 模式下由这里接管校验：只放行回环与私网地址（含
/// `localhost`）且端口等于监听端口；公网域名/公网 IP、端口不符或 `Origin: null` 一律拒绝。
#[cfg(feature = "headless")]
pub(crate) mod lan_guard {
    use axum::http::{header, HeaderMap};
    use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

    pub(crate) fn enabled() -> bool {
        std::env::var("MIJIA_ALLOW_LAN")
            .map(|v| v == "1" || v.eq_ignore_ascii_case("true"))
            .unwrap_or(false)
    }

    pub(crate) fn request_allowed(headers: &HeaderMap, port: u16) -> bool {
        let host = headers
            .get(header::HOST)
            .and_then(|value| value.to_str().ok());
        if !host.is_some_and(|host| host_allowed(host, port)) {
            return false;
        }
        match headers.get(header::ORIGIN) {
            None => true,
            Some(origin) => origin
                .to_str()
                .map(|origin| origin_allowed(origin, port))
                .unwrap_or(false),
        }
    }

    pub(crate) fn host_allowed(raw: &str, port: u16) -> bool {
        let Some((host, host_port)) = split_authority(raw) else {
            return false;
        };
        host_port == port && host_is_local(&host)
    }

    pub(crate) fn origin_allowed(raw: &str, port: u16) -> bool {
        let value = raw.trim();
        let Some(authority) = value
            .strip_prefix("http://")
            .or_else(|| value.strip_prefix("https://"))
        else {
            return false;
        };
        if authority.contains('/') {
            return false;
        }
        host_allowed(authority, port)
    }

    fn split_authority(value: &str) -> Option<(String, u16)> {
        let value = value.trim();
        if let Some(rest) = value.strip_prefix('[') {
            let (host, tail) = rest.split_once(']')?;
            let port = tail.strip_prefix(':')?.parse::<u16>().ok()?;
            return Some((host.to_ascii_lowercase(), port));
        }
        let (host, port) = value.rsplit_once(':')?;
        if host.is_empty() || host.contains(':') {
            return None;
        }
        Some((host.to_ascii_lowercase(), port.parse::<u16>().ok()?))
    }

    fn host_is_local(host: &str) -> bool {
        if host.eq_ignore_ascii_case("localhost") {
            return true;
        }
        match host.parse::<IpAddr>() {
            Ok(IpAddr::V4(v4)) => v4_allowed(v4),
            Ok(IpAddr::V6(v6)) => v6_allowed(v6),
            Err(_) => false,
        }
    }

    fn v4_allowed(ip: Ipv4Addr) -> bool {
        ip.is_loopback() || ip.is_private() || ip.is_link_local()
    }

    fn v6_allowed(ip: Ipv6Addr) -> bool {
        if ip.is_loopback() {
            return true;
        }
        let segments = ip.segments();
        let unique_local = (segments[0] & 0xfe00) == 0xfc00;
        let link_local = (segments[0] & 0xffc0) == 0xfe80;
        unique_local || link_local || ip.to_ipv4_mapped().is_some_and(v4_allowed)
    }

    #[cfg(test)]
    mod tests {
        use super::*;
        use crate::mcp::transport::no_auth_effective;

        #[test]
        fn accepts_loopback_and_private_hosts_on_listen_port() {
            for host in [
                "localhost:8765",
                "127.0.0.1:8765",
                "10.0.0.7:8765",
                "172.16.5.4:8765",
                "192.168.1.5:8765",
                "169.254.1.2:8765",
                "[::1]:8765",
                "[fe80::1]:8765",
                "[fd00::12]:8765",
                "[::ffff:192.168.1.5]:8765",
            ] {
                assert!(host_allowed(host, 8765), "{host} should be allowed");
            }
        }

        #[test]
        fn rejects_public_hosts_and_dns_names() {
            for host in [
                "evil.example.com:8765",
                "8.8.8.8:8765",
                "172.32.0.1:8765",
                "[2001:db8::1]:8765",
                "0.0.0.0:8765",
                "192.168.1.5",
                "192.168.1.5:9999",
                "",
            ] {
                assert!(!host_allowed(host, 8765), "{host} should be rejected");
            }
        }

        #[test]
        fn origin_must_match_same_port_and_private_host() {
            assert!(origin_allowed("http://192.168.1.5:8765", 8765));
            assert!(origin_allowed("http://localhost:8765", 8765));
            assert!(!origin_allowed("http://192.168.1.5:9999", 8765));
            assert!(!origin_allowed("https://evil.example.com:8765", 8765));
            assert!(!origin_allowed("null", 8765));
            assert!(!origin_allowed("http://192.168.1.5:8765/path", 8765));
        }

        #[test]
        fn no_auth_is_ignored_in_lan_mode() {
            assert!(no_auth_effective(true, false));
            assert!(!no_auth_effective(true, true));
            assert!(!no_auth_effective(false, false));
        }
    }
}

pub struct Manager {
    pub engine: Arc<Engine>,
    cancel: Mutex<CancellationToken>,
    pub status: Mutex<Value>,
    tasks: Mutex<Vec<tokio::task::JoinHandle<()>>>,
    restart: tokio::sync::Mutex<()>,
}
impl Manager {
    pub fn new(app: AppHandle, settings: Arc<Store>) -> Arc<Self> {
        Arc::new(Self {
            engine: Engine::new(app, settings),
            cancel: Mutex::new(CancellationToken::new()),
            status: Mutex::new(json!({"state":"stopped"})),
            tasks: Mutex::new(vec![]),
            restart: tokio::sync::Mutex::new(()),
        })
    }
    pub fn status(&self) -> Value {
        self.status
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }
    pub async fn stop(&self) {
        self.cancel.lock().unwrap().cancel();
        self.engine
            .key_epoch
            .fetch_add(1, std::sync::atomic::Ordering::AcqRel);
        let tasks = std::mem::take(&mut *self.tasks.lock().unwrap());
        for mut task in tasks {
            if tokio::time::timeout(std::time::Duration::from_secs(3), &mut task)
                .await
                .is_err()
            {
                task.abort();
                let _ = task.await;
            }
        }
        self.engine.stop().await;
        *self.status.lock().unwrap() = json!({"state":"stopped"});
    }
    pub async fn restart(self: &Arc<Self>) -> Result<()> {
        let _guard = self.restart.lock().await;
        self.stop().await;
        self.engine.watch_account().await;
        let settings = self.engine.settings.get().mcp;
        if !settings.enabled {
            return Ok(());
        }
        let key = local_secret::access_key()?;
        let cancel = CancellationToken::new();
        *self.cancel.lock().unwrap() = cancel.clone();
        #[cfg(feature = "desktop")]
        let address = SocketAddr::from(([127, 0, 0, 1], settings.local_port));
        #[cfg(feature = "headless")]
        let address: SocketAddr = std::env::var("MIJIA_BIND_ADDR")
            .ok()
            .and_then(|v| v.parse().ok())
            .unwrap_or_else(|| SocketAddr::from(([127, 0, 0, 1], settings.local_port)));
        let bind_ip = address.ip();
        let local = tokio::net::TcpListener::bind(address)
            .await
            .map_err(|_| AppError::new("portInUse", "本机 MCP 端口不可用。", false))?;
        let app = router(self.engine.clone(), key, address, cancel.clone());
        let local_cancel = cancel.clone();
        let task = tokio::spawn(async move {
            let _ = axum::serve(local, app)
                .with_graceful_shutdown(local_cancel.cancelled_owned())
                .await;
        });
        self.tasks.lock().unwrap().push(task);
        *self.status.lock().unwrap() = json!({
            "state":"running",
            "bind":address.to_string(),
            "localUrl":format!("http://{}:{}/mcp", bind_ip, settings.local_port)
        });
        Ok(())
    }
    pub async fn apply(self: &Arc<Self>) {
        if let Err(error) = self.restart().await {
            *self.status.lock().unwrap() = json!({"state":"error","error":error});
        }
        #[cfg(feature = "desktop")]
        use tauri::Emitter;
        let _ = self.engine.app.emit("application-settings-changed", ());
    }
}
fn router(
    engine: Arc<Engine>,
    key: String,
    address: SocketAddr,
    cancel: CancellationToken,
) -> Router {
    let epoch = engine.key_epoch.load(std::sync::atomic::Ordering::Acquire);
    let factory = engine.clone();
    let mut config = StreamableHttpServerConfig::default();
    config.cancellation_token = cancel;
    config.json_response = true;
    #[cfg(feature = "desktop")]
    {
        config.allowed_hosts = vec![address.to_string()];
        config.allowed_origins = vec![format!("http://{}", address)];
        if address.ip().is_loopback() {
            config
                .allowed_hosts
                .push(format!("localhost:{}", address.port()));
            config
                .allowed_origins
                .push(format!("http://localhost:{}", address.port()));
        }
    }
    #[cfg(feature = "headless")]
    {
        // 局域网模式：手机地址随网络变化，rmcp 的精确主机白名单无法表达，因此清空其列表，
        // 改由下面的 lan_guard 中间件只放行回环与私网地址（Bearer 仍然是准入凭证）。
        let allow_lan = lan_guard::enabled();
        if allow_lan {
            config.allowed_hosts.clear();
            config.allowed_origins.clear();
        } else {
            config.allowed_hosts = vec![address.to_string()];
            config.allowed_origins = vec![format!("http://{}", address)];
            if address.ip().is_loopback() {
                config
                    .allowed_hosts
                    .push(format!("localhost:{}", address.port()));
                config
                    .allowed_origins
                    .push(format!("http://localhost:{}", address.port()));
            }
        }
    }
    #[cfg(feature = "headless")]
    let lan_guard_port = address.port();
    let service = StreamableHttpService::new(
        move || Ok(Handler(factory.clone(), epoch)),
        Arc::new(LocalSessionManager::default()),
        config,
    );
    let concurrency = Arc::new(tokio::sync::Semaphore::new(16));
    let bearer = Arc::new(zeroize::Zeroizing::new(format!("Bearer {key}")));
    Router::new()
        .nest_service("/mcp", service)
        .layer(DefaultBodyLimit::max(2 * 1024 * 1024))
        .layer(middleware::from_fn(
            move |req: Request<Body>, next: Next| {
                let expected = bearer.clone();
                let permits = concurrency.clone();
                let engine = engine.clone();
                async move {
                    if epoch != engine.key_epoch.load(std::sync::atomic::Ordering::Acquire)
                        || !engine.settings.get().mcp.enabled
                    {
                        return Response::builder()
                            .status(StatusCode::SERVICE_UNAVAILABLE)
                            .body(Body::empty())
                            .unwrap();
                    }
                    #[cfg(feature = "headless")]
                    if lan_guard::enabled() && !lan_guard::request_allowed(req.headers(), lan_guard_port) {
                        return Response::builder()
                            .status(StatusCode::FORBIDDEN)
                            .body(Body::empty())
                            .unwrap();
                    }
                    if let Some(response)=bearer_rejection(req.headers().get("authorization"),expected.as_bytes()){return response;}
                    let Ok(_permit) = permits.try_acquire_owned() else {
                        return Response::builder()
                            .status(StatusCode::TOO_MANY_REQUESTS)
                            .body(Body::empty())
                            .unwrap();
                    };
                    let (parts, body) = req.into_parts();
                    let body = match tokio::time::timeout(
                        std::time::Duration::from_secs(5),
                        axum::body::to_bytes(body, 2 * 1024 * 1024),
                    )
                    .await
                    {
                        Ok(Ok(bytes)) => bytes,
                        _ => {
                            return Response::builder()
                                .status(StatusCode::PAYLOAD_TOO_LARGE)
                                .body(Body::empty())
                                .unwrap()
                        }
                    };
                    next.run(Request::from_parts(parts, Body::from(body))).await
                }
            },
        ))
}
