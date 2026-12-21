// No console window on Windows release builds.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    // WebKitGTK 2.42+ DMA-BUF compositing leaks nvidia_drm sync fence FDs (EMFILE -24) on NVIDIA
    // Linux drivers, causing compositor stalls and full desktop freezes. Disable DMA-BUF by default
    // on Linux unless the user explicitly configured it.
    #[cfg(target_os = "linux")]
    if std::env::var_os("WEBKIT_DISABLE_DMABUF_RENDERER").is_none() {
        // SAFETY: Called at the very start of main() before any threads or GTK/WebKit are created.
        unsafe { std::env::set_var("WEBKIT_DISABLE_DMABUF_RENDERER", "1") };
    }
    nhako_desktop::run();
}
