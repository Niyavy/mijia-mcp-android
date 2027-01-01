//! Android credential backend for the headless build.
//!
//! Upstream uses the platform keyring. There is no Android backend in
//! keyring 3.6.3, so on Android we install a custom builder backed by a
//! root-only file. Secrets are encrypted with AES-256-GCM; the master key is
//! generated on first run and stored with 0600 permissions. This is not the
//! Android Keystore, but it keeps tokens out of plain text and out of MCP/DTOs.

use std::{any::Any, fs, io::Write, path::PathBuf, sync::OnceLock};

use keyring::{
    credential::{Credential, CredentialApi, CredentialBuilderApi, CredentialPersistence},
    set_default_credential_builder, Error,
};
use ring::aead::{Aad, LessSafeKey, Nonce, UnboundKey, AES_256_GCM};

const MASTER_LEN: usize = 32;
const NONCE_LEN: usize = 12;

static ROOT: OnceLock<PathBuf> = OnceLock::new();
static MASTER: OnceLock<LessSafeKey> = OnceLock::new();

fn root() -> &'static PathBuf {
    ROOT.get_or_init(|| {
        let path = std::env::var_os("MIJIA_DATA_DIR")
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("/data/local/tmp/mijia-headless"));
        let _ = fs::create_dir_all(&path);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let _ = fs::set_permissions(&path, fs::Permissions::from_mode(0o700));
        }
        path
    })
}

fn master() -> &'static LessSafeKey {
    MASTER.get_or_init(|| {
        let path = root().join("master.key");
        let bytes = match fs::read(&path) {
            Ok(b) if b.len() == MASTER_LEN => b,
            _ => {
                let mut b = vec![0u8; MASTER_LEN];
                ring::rand::SecureRandom::fill(&ring::rand::SystemRandom::new(), &mut b)
                    .expect("RNG");
                let mut file = fs::File::create(&path).expect("create master key");
                #[cfg(unix)]
                {
                    use std::os::unix::fs::PermissionsExt;
                    let _ = file.set_permissions(fs::Permissions::from_mode(0o600));
                }
                file.write_all(&b).expect("write master key");
                b
            }
        };
        let key = UnboundKey::new(&AES_256_GCM, &bytes).expect("AES-256-GCM key");
        LessSafeKey::new(key)
    })
}

fn entry_path(target: &Option<String>, service: &str, user: &str) -> PathBuf {
    let raw = format!("{}|{}|{}", target.as_deref().unwrap_or(""), service, user);
    let digest = ring::digest::digest(&ring::digest::SHA256, raw.as_bytes());
    let name = digest
        .as_ref()
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect::<String>();
    root().join(format!("cred-{name}.bin"))
}

struct FileCredential {
    path: PathBuf,
}

impl CredentialApi for FileCredential {
    fn set_secret(&self, secret: &[u8]) -> keyring::Result<()> {
        let mut nonce_bytes = [0u8; NONCE_LEN];
        ring::rand::SecureRandom::fill(&ring::rand::SystemRandom::new(), &mut nonce_bytes)
            .map_err(|_| Error::NoStorageAccess(Box::new(std::io::Error::other("rng"))))?;
        let mut sealed = secret.to_vec();
        master()
            .seal_in_place_append_tag(
                Nonce::assume_unique_for_key(nonce_bytes),
                Aad::empty(),
                &mut sealed,
            )
            .map_err(|_| Error::NoStorageAccess(Box::new(std::io::Error::other("seal"))))?;
        let mut out = nonce_bytes.to_vec();
        out.extend_from_slice(&sealed);
        fs::write(&self.path, &out).map_err(|e| Error::NoStorageAccess(Box::new(e)))?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let _ = fs::set_permissions(&self.path, fs::Permissions::from_mode(0o600));
        }
        Ok(())
    }

    fn get_secret(&self) -> keyring::Result<Vec<u8>> {
        let bytes = fs::read(&self.path).map_err(|e| match e.kind() {
            std::io::ErrorKind::NotFound => Error::NoEntry,
            _ => Error::NoStorageAccess(Box::new(e)),
        })?;
        if bytes.len() < NONCE_LEN + 16 {
            return Err(Error::NoStorageAccess(Box::new(std::io::Error::other(
                "short credential",
            ))));
        }
        let nonce = Nonce::assume_unique_for_key(bytes[..NONCE_LEN].try_into().unwrap());
        let mut sealed = bytes[NONCE_LEN..].to_vec();
        let plain = master()
            .open_in_place(nonce, Aad::empty(), &mut sealed)
            .map_err(|_| Error::NoStorageAccess(Box::new(std::io::Error::other("open"))))?;
        Ok(plain.to_vec())
    }

    fn delete_credential(&self) -> keyring::Result<()> {
        match fs::remove_file(&self.path) {
            Ok(()) => Ok(()),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Err(Error::NoEntry),
            Err(e) => Err(Error::NoStorageAccess(Box::new(e))),
        }
    }

    fn as_any(&self) -> &dyn Any {
        self
    }
}

struct FileBuilder;

impl CredentialBuilderApi for FileBuilder {
    fn build(
        &self,
        target: Option<&str>,
        service: &str,
        user: &str,
    ) -> keyring::Result<Box<Credential>> {
        Ok(Box::new(FileCredential {
            path: entry_path(&target.map(str::to_owned), service, user),
        }))
    }

    fn as_any(&self) -> &dyn Any {
        self
    }

    fn persistence(&self) -> CredentialPersistence {
        CredentialPersistence::UntilDelete
    }
}

/// Install the Android file-backed credential store. Call before any
/// keyring::Entry is created (i.e., at the top of main).
pub fn install() {
    set_default_credential_builder(Box::new(FileBuilder));
}
