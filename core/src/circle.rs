//! Beam Device Circle: RM0, zero-server, end-to-end encrypted P2P roster sync.
//!
//! Devices in your Circle share a random 32-byte `circle_id` and 32-byte `secret`. Whenever any
//! two trusted Circle devices connect over `nhako/1` (LAN or WAN via iroh/n0 relays), they
//! exchange a keyed-BLAKE3-authenticated `CircleSync` record inside `HelloExt`. Adding a new
//! device once to any Circle member automatically propagates it (and its FCM wake token) to all
//! other members, and revoking a device propagates a tombstone everywhere.

use iroh::EndpointId;
use rand::Rng;
use serde::{Deserialize, Serialize};

use crate::types::{DeviceKind, OsPlatform};
use crate::wire::DeviceInfo;

/// Hard cap on members in one Circle so `CircleSync` stays well under a few kilobytes in `HelloExt`.
pub const CIRCLE_MAX_MEMBERS: usize = 64;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CircleMember {
    pub id: EndpointId,
    pub name: String,
    pub kind: DeviceKind,
    pub os: OsPlatform,
    #[serde(default)]
    pub wake: Option<String>,
    /// Epoch milliseconds of the last change to this member record (LWW conflict resolution).
    pub updated_at: u64,
    #[serde(default)]
    pub revoked: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CircleState {
    pub circle_id: [u8; 32],
    pub secret: [u8; 32],
    #[serde(default)]
    pub members: Vec<CircleMember>,
}

/// Wire payload carried in `HelloExt` (record kind 5) between mutually trusted devices.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct CircleSync {
    pub circle_id: [u8; 32],
    pub secret: [u8; 32],
    pub members: Vec<CircleMember>,
    pub mac: [u8; 32],
}

/// Lightweight summary exposed to UI clients.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CircleSummary {
    /// First 8 hex chars of `circle_id` for human recognition.
    pub id: String,
    pub active_count: usize,
    pub revoked_count: usize,
}

#[derive(Debug, Default)]
pub struct MergeOutcome {
    pub changed: bool,
    pub self_revoked: bool,
    pub added_or_updated: Vec<CircleMember>,
    pub revoked_ids: Vec<EndpointId>,
}

fn compute_mac(circle_id: &[u8; 32], secret: &[u8; 32], members: &[CircleMember]) -> Option<[u8; 32]> {
    let mut h = blake3::Hasher::new_keyed(secret);
    h.update(b"beam-circle/v1");
    h.update(circle_id);
    let body = postcard::to_stdvec(members).ok()?;
    h.update(&body);
    Some(*h.finalize().as_bytes())
}

fn ct_eq(a: &[u8; 32], b: &[u8; 32]) -> bool {
    blake3::Hash::from_bytes(*a) == blake3::Hash::from_bytes(*b)
}

fn sanitize_member(m: &CircleMember) -> CircleMember {
    let mut clean = m.clone();
    clean.name = crate::text::device_name(&clean.name);
    if clean.name.is_empty() && !clean.revoked {
        clean.name = "Unnamed device".into();
    }
    clean.wake = clean.wake.filter(|w| crate::wake::valid_token(w));
    clean
}

impl CircleSync {
    /// Checks bounds and verifies the keyed BLAKE3 MAC.
    pub fn verify(&self) -> bool {
        if self.members.len() > CIRCLE_MAX_MEMBERS {
            return false;
        }
        compute_mac(&self.circle_id, &self.secret, &self.members).is_some_and(|expected| ct_eq(&expected, &self.mac))
    }
}

impl CircleState {
    pub fn new_random(me: EndpointId, info: &DeviceInfo, wake: Option<String>, now_ms: u64) -> Self {
        let mut rng = rand::rng();
        let mut circle_id = [0u8; 32];
        let mut secret = [0u8; 32];
        rng.fill_bytes(&mut circle_id);
        rng.fill_bytes(&mut secret);
        let mut state = Self {
            circle_id,
            secret,
            members: Vec::new(),
        };
        state.upsert_active(me, info, wake, now_ms);
        state
    }

    pub fn summary(&self) -> CircleSummary {
        let active_count = self.members.iter().filter(|m| !m.revoked).count();
        let revoked_count = self.members.len() - active_count;
        CircleSummary {
            id: data_encoding::HEXLOWER.encode(&self.circle_id[..4]),
            active_count,
            revoked_count,
        }
    }

    pub fn to_sync(&self) -> Option<CircleSync> {
        let mut members = self.members.clone();
        members.truncate(CIRCLE_MAX_MEMBERS);
        let mac = compute_mac(&self.circle_id, &self.secret, &members)?;
        Some(CircleSync {
            circle_id: self.circle_id,
            secret: self.secret,
            members,
            mac,
        })
    }

    fn ensure_slot(&mut self) -> bool {
        if self.members.len() < CIRCLE_MAX_MEMBERS {
            return true;
        }
        if let Some(pos) = self
            .members
            .iter()
            .enumerate()
            .filter(|(_, m)| m.revoked)
            .min_by_key(|(_, m)| m.updated_at)
            .map(|(i, _)| i)
        {
            self.members.remove(pos);
            return true;
        }
        false
    }

    /// Inserts or updates an active member (respecting `CIRCLE_MAX_MEMBERS`).
    pub fn upsert_active(&mut self, id: EndpointId, info: &DeviceInfo, wake: Option<String>, now_ms: u64) -> bool {
        let clean_name = crate::text::device_name(&info.name);
        let name = if clean_name.is_empty() { "Unnamed device".into() } else { clean_name };
        let wake = wake.filter(|w| crate::wake::valid_token(w));
        if let Some(m) = self.members.iter_mut().find(|m| m.id == id) {
            let same = !m.revoked && m.name == name && m.kind == info.kind && m.os == info.os && m.wake == wake;
            if same {
                return false;
            }
            m.name = name;
            m.kind = info.kind;
            m.os = info.os;
            m.wake = wake;
            m.revoked = false;
            m.updated_at = now_ms.max(m.updated_at.saturating_add(1));
            return true;
        }
        if !self.ensure_slot() {
            return false;
        }
        self.members.push(CircleMember {
            id,
            name,
            kind: info.kind,
            os: info.os,
            wake,
            updated_at: now_ms,
            revoked: false,
        });
        true
    }

    /// Marks `id` as revoked (tombstone) so the revocation propagates to all other Circle devices.
    pub fn revoke(&mut self, id: EndpointId, now_ms: u64) -> bool {
        if let Some(m) = self.members.iter_mut().find(|m| m.id == id) {
            if m.revoked {
                return false;
            }
            m.revoked = true;
            m.wake = None;
            m.updated_at = now_ms.max(m.updated_at.saturating_add(1));
            return true;
        }
        if !self.ensure_slot() {
            return false;
        }
        self.members.push(CircleMember {
            id,
            name: String::new(),
            kind: DeviceKind::Phone,
            os: OsPlatform::Unknown,
            wake: None,
            updated_at: now_ms,
            revoked: true,
        });
        true
    }

    /// Merges a verified `CircleSync` from a trusted peer using LWW CRDT rules.
    /// Revocation wins timestamp ties for safety.
    /// If two trusted devices created separate Circles independently (e.g. during simultaneous
    /// Nearby Trust Ask), the lexicographically smaller `circle_id` wins deterministically so both
    /// sides converge to one Circle without split-brain.
    pub fn merge(&mut self, incoming: &CircleSync, my_id: EndpointId) -> MergeOutcome {
        let mut out = MergeOutcome::default();
        if !incoming.verify() {
            return out;
        }
        if self.circle_id != incoming.circle_id {
            if incoming.circle_id < self.circle_id {
                self.circle_id = incoming.circle_id;
                self.secret = incoming.secret;
                out.changed = true;
            } else {
                return out;
            }
        } else if !ct_eq(&self.secret, &incoming.secret) {
            return out;
        }
        for raw in &incoming.members {
            let remote = sanitize_member(raw);
            if remote.id == my_id && remote.revoked {
                out.self_revoked = true;
                out.changed = true;
                continue;
            }
            let take = match self.members.iter_mut().find(|m| m.id == remote.id) {
                Some(local) => {
                    let newer = remote.updated_at > local.updated_at || (remote.updated_at == local.updated_at && remote.revoked && !local.revoked);
                    if newer && *local != remote {
                        *local = remote.clone();
                        true
                    } else {
                        false
                    }
                }
                None => {
                    if self.ensure_slot() {
                        self.members.push(remote.clone());
                        true
                    } else {
                        false
                    }
                }
            };
            if take {
                out.changed = true;
                if remote.id != my_id {
                    if remote.revoked {
                        out.revoked_ids.push(remote.id);
                    } else {
                        out.added_or_updated.push(remote);
                    }
                }
            }
        }
        out
    }

    /// Adopts a verified `CircleSync` when this device does not belong to a Circle yet.
    /// Returns `None` if `my_id` is already revoked in `incoming` (prevents self-resurrection).
    pub fn adopt(incoming: &CircleSync, my_id: EndpointId, my_info: &DeviceInfo, my_wake: Option<String>, now_ms: u64) -> Option<(Self, MergeOutcome)> {
        if !incoming.verify() {
            return None;
        }
        if incoming.members.iter().any(|m| m.id == my_id && m.revoked) {
            return None;
        }
        let mut state = Self {
            circle_id: incoming.circle_id,
            secret: incoming.secret,
            members: Vec::new(),
        };
        let mut out = state.merge(incoming, my_id);
        state.upsert_active(my_id, my_info, my_wake, now_ms);
        out.changed = true;
        Some((state, out))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use iroh::SecretKey;

    fn mk_id() -> EndpointId {
        SecretKey::generate().public()
    }

    fn info(name: &str, kind: DeviceKind) -> DeviceInfo {
        DeviceInfo {
            name: name.into(),
            kind,
            os: OsPlatform::Linux,
        }
    }

    #[test]
    fn mac_verifies_and_rejects_tampering() {
        let a = mk_id();
        let circle = CircleState::new_random(a, &info("kimmain", DeviceKind::Desktop), None, 1000);
        let mut sync = circle.to_sync().unwrap();
        assert!(sync.verify());
        sync.members[0].name = "evil".into();
        assert!(!sync.verify());
    }

    #[test]
    fn transitive_three_device_sync_and_revocation() {
        let (a, b, c) = (mk_id(), mk_id(), mk_id());
        let valid_fcm_b = "fcm_token_device_b_0123456789abcdef0123456789";
        let valid_fcm_c = "fcm_token_device_c_0123456789abcdef0123456789";
        let mut circle_a = CircleState::new_random(a, &info("kimmain", DeviceKind::Desktop), None, 1000);
        circle_a.upsert_active(b, &info("Z Flip5", DeviceKind::Phone), Some(valid_fcm_b.into()), 1100);

        // Device C joins by receiving A's sync -> C learns B + B's wake token!
        let sync_a = circle_a.to_sync().unwrap();
        let (mut circle_c, out_c) = CircleState::adopt(&sync_a, c, &info("Tab S9 FE", DeviceKind::Tablet), Some(valid_fcm_c.into()), 1200).unwrap();
        assert!(out_c.added_or_updated.iter().any(|m| m.id == b && m.wake.as_deref() == Some(valid_fcm_b)));

        // C syncs back to A -> A learns C.
        let out_a = circle_a.merge(&circle_c.to_sync().unwrap(), a);
        assert!(out_a.added_or_updated.iter().any(|m| m.id == c));

        // A revokes B -> syncs to C -> C revokes B too!
        assert!(circle_a.revoke(b, 2000));
        let out_c_rev = circle_c.merge(&circle_a.to_sync().unwrap(), c);
        assert_eq!(out_c_rev.revoked_ids, vec![b]);
        assert!(circle_c.members.iter().find(|m| m.id == b).unwrap().revoked);
    }

    #[test]
    fn revocation_wins_timestamp_ties() {
        let (a, b) = (mk_id(), mk_id());
        let mut c1 = CircleState::new_random(a, &info("A", DeviceKind::Desktop), None, 1000);
        c1.upsert_active(b, &info("B", DeviceKind::Phone), None, 1500);
        let mut c2 = c1.clone();
        // Force identical timestamp tie where c2 has revoked=true.
        c2.members.iter_mut().find(|m| m.id == b).unwrap().revoked = true;
        let out = c1.merge(&c2.to_sync().unwrap(), a);
        assert_eq!(out.revoked_ids, vec![b]);
    }

    #[test]
    fn split_brain_circles_converge_deterministically() {
        let (a, b) = (mk_id(), mk_id());
        let mut ca = CircleState::new_random(a, &info("A", DeviceKind::Desktop), None, 1000);
        let mut cb = CircleState::new_random(b, &info("B", DeviceKind::Phone), None, 1000);
        // Simulate simultaneous Nearby Trust Ask creating two independent Circles.
        let win_id = ca.circle_id.min(cb.circle_id);
        let sync_a = ca.to_sync().unwrap();
        let sync_b = cb.to_sync().unwrap();
        ca.merge(&sync_b, a);
        cb.merge(&sync_a, b);
        assert_eq!(ca.circle_id, win_id);
        assert_eq!(cb.circle_id, win_id);
        assert_eq!(ca.secret, cb.secret);
    }

    #[test]
    fn revoked_device_cannot_self_resurrect_via_adopt() {
        let (a, b) = (mk_id(), mk_id());
        let mut ca = CircleState::new_random(a, &info("A", DeviceKind::Desktop), None, 1000);
        ca.upsert_active(b, &info("B", DeviceKind::Phone), None, 1100);
        ca.revoke(b, 1200);
        assert!(CircleState::adopt(&ca.to_sync().unwrap(), b, &info("B", DeviceKind::Phone), None, 1300).is_none());
    }
}
