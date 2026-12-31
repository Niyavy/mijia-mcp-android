//! Headless Android port support: a minimal AppHandle replacement.
//!
//! The upstream MCP engine only uses two AppHandle capabilities:
//!   - `state::<AppState>()` to reach the shared account/device state
//!   - `emit()` to notify the desktop UI (no-op in headless mode)

use std::{any::Any, sync::Arc};

use crate::state::AppState;

#[derive(Clone)]
pub struct AppHandle {
    state: Arc<AppState>,
}

impl AppHandle {
    pub fn new(state: Arc<AppState>) -> Self {
        Self { state }
    }

    /// Mirror tauri::Manager::state::<T>() -> State<T> (Deref<Target=T>).
    /// Only AppState is ever requested by the MCP engine.
    pub fn state<T: 'static>(&self) -> &T {
        let any: &dyn Any = self.state.as_ref();
        any.downcast_ref::<T>()
            .expect("headless AppHandle only stores AppState")
    }

    pub fn emit(&self, _event: &str, _payload: impl serde::Serialize) {}
}
