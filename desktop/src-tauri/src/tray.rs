//! L'icône près de l'horloge : tout ce qui sert sans ouvrir la fenêtre. Elle rougit pendant l'écoute.

use crate::{apply_bubble_enabled, commands, settings::Settings, show_main, store, system, toggle_dictation, voice, AppState};
use std::collections::HashMap;
use std::sync::Mutex;
use tauri::image::Image;
use tauri::menu::{CheckMenuItem, Menu, MenuItem, PredefinedMenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, Wry};

pub struct Items {
    plain: Vec<(&'static str, MenuItem<Wry>)>,
    checks: Vec<(&'static str, CheckMenuItem<Wry>)>,
    tip: Mutex<[String; 2]>,
}

/// Les mots viennent de l'interface, dans la langue choisie ; ceux-ci ne servent qu'à l'ouverture.
pub fn build(app: &AppHandle, s: &Settings) -> tauri::Result<()> {
    let plain = |id: &'static str, text: &str| MenuItem::with_id(app, id, text, true, None::<&str>).map(|i| (id, i));
    let check = |id: &'static str, text: &str, on: bool| CheckMenuItem::with_id(app, id, text, true, on, None::<&str>).map(|i| (id, i));
    let (record, show, quit) = (plain("record", "Dictate")?, plain("show", "Open Flow")?, plain("quit", "Quit")?);
    let (bubble, hotkey, start) = (check("bubble", "Bubble", s.bubble_enabled)?, check("hotkey", "Shortcut", s.hotkey_enabled)?, check("autostart", "Start with the computer", s.autostart)?);
    let (one, two) = (PredefinedMenuItem::separator(app)?, PredefinedMenuItem::separator(app)?);
    let menu = Menu::with_items(app, &[&record.1, &show.1, &one, &bubble.1, &hotkey.1, &start.1, &two, &quit.1])?;
    let mut tray = TrayIconBuilder::with_id("main")
        .menu(&menu)
        .show_menu_on_left_click(false)
        .tooltip("Open Flow")
        .on_menu_event(|app, event| match event.id().as_ref() {
            "show" => show_main(app),
            "record" => toggle_dictation(app),
            "bubble" => apply_bubble_enabled(app, !current(app).bubble_enabled),
            "hotkey" => change(app, |s| s.hotkey_enabled = !s.hotkey_enabled),
            "autostart" => {
                let wanted = !current(app).autostart;
                if system::set_autostart(wanted).is_ok() {
                    change(app, |s| s.autostart = wanted);
                } else {
                    sync(app, &current(app));
                }
            }
            "quit" => {
                voice::close();
                app.exit(0)
            }
            _ => {}
        })
        .on_tray_icon_event(|tray, event| {
            if let TrayIconEvent::Click { button: MouseButton::Left, button_state: MouseButtonState::Up, .. } = event {
                show_main(tray.app_handle());
            }
        });
    if let Some(icon) = app.default_window_icon().cloned() {
        tray = tray.icon(icon);
    }
    tray.build(app)?;
    app.manage(Items { plain: vec![record, show, quit], checks: vec![bubble, hotkey, start], tip: Mutex::new(["Open Flow".into(), "Open Flow".into()]) });
    Ok(())
}

fn current(app: &AppHandle) -> Settings {
    app.state::<AppState>().settings.lock().map(|s| s.clone()).unwrap_or_default()
}

fn change(app: &AppHandle, edit: impl FnOnce(&mut Settings)) {
    let mut s = current(app);
    edit(&mut s);
    if let Ok(mut guard) = app.state::<AppState>().settings.lock() {
        *guard = s.clone();
    }
    let _ = commands::apply_hotkey(app);
    let _ = store::save_settings(&s);
    sync(app, &s);
    let _ = app.emit_to("main", "settings-changed", ());
}

/// Les coches suivent les réglages, d'où qu'ils soient changés.
pub fn sync(app: &AppHandle, s: &Settings) {
    if let Some(items) = app.try_state::<Items>() {
        for (id, item) in &items.checks {
            let _ = item.set_checked(match *id {
                "bubble" => s.bubble_enabled,
                "hotkey" => s.hotkey_enabled,
                _ => s.autostart,
            });
        }
    }
}

pub fn words(app: &AppHandle, words: &HashMap<String, String>) {
    if let Some(items) = app.try_state::<Items>() {
        for (id, item) in &items.plain {
            if let Some(w) = words.get(*id) { let _ = item.set_text(w); }
        }
        for (id, item) in &items.checks {
            if let Some(w) = words.get(*id) { let _ = item.set_text(w); }
        }
        if let Ok(mut tip) = items.tip.lock() {
            *tip = [words.get("tip").cloned().unwrap_or_else(|| "Open Flow".into()), words.get("listening").cloned().unwrap_or_else(|| "Open Flow".into())];
        }
    }
    listening(app, false);
}

/// Un point rouge sur l'icône : le micro est ouvert.
pub fn listening(app: &AppHandle, on: bool) {
    let Some(tray) = app.tray_by_id("main") else { return };
    if let Some(tip) = app.try_state::<Items>().and_then(|i| i.tip.lock().ok().map(|t| t[on as usize].clone())) {
        let _ = tray.set_tooltip(Some(tip));
    }
    let Some(icon) = app.default_window_icon() else { return };
    let (w, h) = (icon.width(), icon.height());
    let mut px = icon.rgba().to_vec();
    if on {
        let (r, cx, cy) = (w as f32 * 0.27, w as f32 * 0.72, h as f32 * 0.72);
        for y in 0..h {
            for x in 0..w {
                let d = ((x as f32 + 0.5 - cx).powi(2) + (y as f32 + 0.5 - cy).powi(2)).sqrt();
                if d < r + 1.0 {
                    let c: [u8; 4] = if d < r * 0.78 { [229, 48, 74, 255] } else { [255, 255, 255, 255] };
                    let i = ((y * w + x) * 4) as usize;
                    px[i..i + 4].copy_from_slice(&c);
                }
            }
        }
    }
    let _ = tray.set_icon(Some(Image::new_owned(px, w, h)));
}
