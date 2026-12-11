//! Advertises the hub on the local network so phones can find it.

use anyhow::Result;
pub use mdns_sd::ServiceDaemon;
use mdns_sd::ServiceInfo;

use crate::{PROTOCOL, SERVICE_TYPE};

/// Keeps advertising while the returned daemon is alive.
pub fn advertise(hub_id: &str, hub_name: &str, port: u16) -> Result<ServiceDaemon> {
    let daemon = ServiceDaemon::new()?;
    let short: String = hub_id.chars().filter(|c| c.is_ascii_alphanumeric()).take(8).collect();
    let host = format!("songsgate-{short}.local.");
    let instance: String = hub_name
        .chars()
        .map(|c| if c.is_alphanumeric() || c == '-' || c == ' ' { c } else { '-' })
        .take(40)
        .collect();
    let instance = if instance.trim().is_empty() { format!("Songs-Gate {short}") } else { instance };
    let proto = PROTOCOL.to_string();
    let props = [("id", hub_id), ("name", hub_name), ("proto", proto.as_str())];
    let info = ServiceInfo::new(SERVICE_TYPE, &instance, &host, "", port, &props[..])?.enable_addr_auto();
    daemon.register(info)?;
    Ok(daemon)
}
