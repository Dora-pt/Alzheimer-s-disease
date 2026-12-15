use std::fs;
use std::path::PathBuf;
use tauri::Manager;

const MAX_DRAFT_BYTES: usize = 5 * 1024 * 1024;

fn validate_draft_key(draft_key: &str) -> Result<(), String> {
    let valid = !draft_key.is_empty()
        && draft_key.len() <= 128
        && draft_key
            .bytes()
            .all(|ch| ch.is_ascii_alphanumeric() || matches!(ch, b'.' | b'_' | b'-'));
    if valid {
        Ok(())
    } else {
        Err("DRAFT_INVALID_KEY".to_string())
    }
}

fn draft_path(app: &tauri::AppHandle, draft_key: &str) -> Result<PathBuf, String> {
    validate_draft_key(draft_key)?;
    let directory = app
        .path()
        .app_data_dir()
        .map_err(|_| "DRAFT_PATH_UNAVAILABLE".to_string())?
        .join("drafts");
    fs::create_dir_all(&directory).map_err(|_| "DRAFT_STORAGE_UNAVAILABLE".to_string())?;
    Ok(directory.join(format!("{draft_key}.dpapi")))
}

#[cfg(target_os = "windows")]
fn protect_for_current_user(plaintext: &[u8]) -> Result<Vec<u8>, String> {
    use std::ptr::{null, null_mut};
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{
        CRYPT_INTEGER_BLOB, CRYPTPROTECT_UI_FORBIDDEN, CryptProtectData,
    };

    let input_len = u32::try_from(plaintext.len()).map_err(|_| "DRAFT_TOO_LARGE".to_string())?;
    let input = CRYPT_INTEGER_BLOB {
        cbData: input_len,
        pbData: plaintext.as_ptr() as *mut u8,
    };
    let mut output = CRYPT_INTEGER_BLOB {
        cbData: 0,
        pbData: null_mut(),
    };
    let result = unsafe {
        CryptProtectData(
            &input,
            null(),
            null(),
            null_mut(),
            null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut output,
        )
    };
    if result == 0 {
        return Err("DRAFT_ENCRYPT_FAILED".to_string());
    }
    let encrypted =
        unsafe { std::slice::from_raw_parts(output.pbData, output.cbData as usize).to_vec() };
    unsafe {
        LocalFree(output.pbData.cast());
    }
    Ok(encrypted)
}

#[cfg(target_os = "windows")]
fn unprotect_for_current_user(ciphertext: &[u8]) -> Result<Vec<u8>, String> {
    use std::ptr::{null, null_mut};
    use windows_sys::Win32::Foundation::LocalFree;
    use windows_sys::Win32::Security::Cryptography::{
        CRYPT_INTEGER_BLOB, CRYPTPROTECT_UI_FORBIDDEN, CryptUnprotectData,
    };

    let input_len = u32::try_from(ciphertext.len()).map_err(|_| "DRAFT_TOO_LARGE".to_string())?;
    let input = CRYPT_INTEGER_BLOB {
        cbData: input_len,
        pbData: ciphertext.as_ptr() as *mut u8,
    };
    let mut output = CRYPT_INTEGER_BLOB {
        cbData: 0,
        pbData: null_mut(),
    };
    let result = unsafe {
        CryptUnprotectData(
            &input,
            null_mut(),
            null(),
            null_mut(),
            null(),
            CRYPTPROTECT_UI_FORBIDDEN,
            &mut output,
        )
    };
    if result == 0 {
        return Err("DRAFT_DECRYPT_FAILED".to_string());
    }
    let plaintext =
        unsafe { std::slice::from_raw_parts(output.pbData, output.cbData as usize).to_vec() };
    unsafe {
        LocalFree(output.pbData.cast());
    }
    Ok(plaintext)
}

#[cfg(not(target_os = "windows"))]
fn protect_for_current_user(_plaintext: &[u8]) -> Result<Vec<u8>, String> {
    Err("DRAFT_DPAPI_UNAVAILABLE".to_string())
}

#[cfg(not(target_os = "windows"))]
fn unprotect_for_current_user(_ciphertext: &[u8]) -> Result<Vec<u8>, String> {
    Err("DRAFT_DPAPI_UNAVAILABLE".to_string())
}

#[tauri::command]
fn save_encrypted_draft(
    app: tauri::AppHandle,
    draft_key: String,
    plaintext: String,
) -> Result<(), String> {
    if plaintext.len() > MAX_DRAFT_BYTES {
        return Err("DRAFT_TOO_LARGE".to_string());
    }
    let path = draft_path(&app, &draft_key)?;
    let encrypted = protect_for_current_user(plaintext.as_bytes())?;
    let temporary = path.with_extension("dpapi.tmp");
    fs::write(&temporary, encrypted).map_err(|_| "DRAFT_WRITE_FAILED".to_string())?;
    if path.exists() {
        fs::remove_file(&path).map_err(|_| "DRAFT_WRITE_FAILED".to_string())?;
    }
    fs::rename(&temporary, &path).map_err(|_| "DRAFT_WRITE_FAILED".to_string())?;
    Ok(())
}

#[tauri::command]
fn load_encrypted_draft(
    app: tauri::AppHandle,
    draft_key: String,
) -> Result<Option<String>, String> {
    let path = draft_path(&app, &draft_key)?;
    if !path.exists() {
        return Ok(None);
    }
    let size = fs::metadata(&path)
        .map_err(|_| "DRAFT_READ_FAILED".to_string())?
        .len();
    if size > (MAX_DRAFT_BYTES + 4096) as u64 {
        return Err("DRAFT_TOO_LARGE".to_string());
    }
    let ciphertext = fs::read(path).map_err(|_| "DRAFT_READ_FAILED".to_string())?;
    let plaintext = unprotect_for_current_user(&ciphertext)?;
    String::from_utf8(plaintext)
        .map(Some)
        .map_err(|_| "DRAFT_INVALID_UTF8".to_string())
}

#[tauri::command]
fn delete_encrypted_draft(app: tauri::AppHandle, draft_key: String) -> Result<(), String> {
    let path = draft_path(&app, &draft_key)?;
    if path.exists() {
        fs::remove_file(path).map_err(|_| "DRAFT_DELETE_FAILED".to_string())?;
    }
    Ok(())
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![
            save_encrypted_draft,
            load_encrypted_draft,
            delete_encrypted_draft
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}

#[cfg(test)]
mod tests {
    use super::validate_draft_key;

    #[test]
    fn accepts_safe_draft_key() {
        assert!(validate_draft_key("assessment.123_v2").is_ok());
    }

    #[test]
    fn rejects_path_traversal() {
        assert!(validate_draft_key("../secret").is_err());
        assert!(validate_draft_key("folder/draft").is_err());
    }

    #[cfg(target_os = "windows")]
    #[test]
    fn dpapi_roundtrip_for_current_user() {
        use super::{protect_for_current_user, unprotect_for_current_user};

        let plaintext = br#"{"schemaVersion":1,"answers":{"mmse_01":"1"}}"#;
        let ciphertext = protect_for_current_user(plaintext).expect("protect should succeed");
        assert_ne!(ciphertext.as_slice(), plaintext);
        let decrypted = unprotect_for_current_user(&ciphertext).expect("unprotect should succeed");
        assert_eq!(decrypted.as_slice(), plaintext);
    }

    #[cfg(target_os = "windows")]
    #[test]
    fn dpapi_rejects_tampered_ciphertext() {
        use super::{protect_for_current_user, unprotect_for_current_user};

        let plaintext = br#"{"schemaVersion":1}"#;
        let mut ciphertext = protect_for_current_user(plaintext).expect("protect should succeed");
        let last = ciphertext.len() - 1;
        ciphertext[last] ^= 0xff;
        assert!(unprotect_for_current_user(&ciphertext).is_err());
    }
}
