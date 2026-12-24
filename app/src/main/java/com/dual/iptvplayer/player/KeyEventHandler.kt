package com.dual.iptvplayer.player

import android.view.KeyEvent
import com.dual.iptvplayer.data.model.PlayerStatus

/**
 * Handles hardware keys from Fire TV Stick, Android TV remote,
 * physical keyboards (emulators), and touch-compatible devices.
 *
 * Remote / Keyboard Mapping:
 *   OK / Enter / Space        → toggle OSD (x1), open channel list (x2)
 *   DPAD_UP / Page Up / W     → next channel (ascending)
 *   DPAD_DOWN / Page Down / S → prev channel (descending)
 *   DPAD_LEFT / A             → open channel list
 *   DPAD_RIGHT / D            → open EPG
 *   CH_UP / + / ]             → next channel
 *   CH_DOWN / - / [           → prev channel
 *   BACK / Escape / Del       → close overlay / exit app (x2)
 *   INFO / MENU / I           → toggle OSD
 *   G / E                     → open EPG guide
 *   L                         → open channel list
 *   0-9                       → go to a channel number
 *   F                         → toggle favorite
 *   M                         → toggle mute
 *   P / Media keys            → play/pause
 */
class KeyEventHandler(
    private val viewModel: PlayerViewModel,
    private val onNavigateBack: () -> Unit,
    private val onFocusOsdButtons: () -> Unit = {},
    private val onDefocusOsdButtons: () -> Unit = {}
) {
    // ── Double-OK detection ──
    private var lastOkTimestamp = 0L
    private val DOUBLE_OK_WINDOW_MS = 400L

    // ── Double-BACK detection ──
    private var backPressCount = 0
    private var lastBackTimestamp = 0L
    private val BACK_WINDOW_MS = 800L

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val state = viewModel.uiState.value
        val isPanelOpen = state.isPlaylistManagerVisible || state.isQuickChannelListVisible ||
            state.isQuickEpgVisible || state.isOptionsVisible

        // ─── Program reminder on screen: OK goes to it, Back dismisses it ───
        if (state.reminder != null && !isPanelOpen && !viewModel.areOsdButtonsFocused && event.repeatCount == 0) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    viewModel.answerReminder(watch = true)
                    return true
                }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                    viewModel.answerReminder(watch = false)
                    return true
                }
            }
        }

        // ─── Channel number ───
        if (!isPanelOpen) {
            val digit = when (event.keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> event.keyCode - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> event.keyCode - KeyEvent.KEYCODE_NUMPAD_0
                else -> -1
            }
            if (digit >= 0) {
                if (event.repeatCount == 0) viewModel.typeDigit(digit)
                return true
            }
            if (state.typedNumber.isNotEmpty()) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        viewModel.tuneTypedNumber()
                        return true
                    }
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                        viewModel.clearTypedNumber()
                        return true
                    }
                }
            }
        }

        // ─── Reset back counter on any non-BACK/ESC key ───
        if (event.keyCode != KeyEvent.KEYCODE_BACK &&
            event.keyCode != KeyEvent.KEYCODE_ESCAPE &&
            event.keyCode != KeyEvent.KEYCODE_FORWARD_DEL) {
            backPressCount = 0
        }

        // ─── Key held down: only channel zapping and list navigation repeat ───
        // (a held BACK used to count as several presses and closed the app)
        if (event.repeatCount > 0) {
            val hasFocusableUi = isPanelOpen || viewModel.areOsdButtonsFocused
            when (event.keyCode) {
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE,
                KeyEvent.KEYCODE_FORWARD_DEL,
                KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_SETTINGS,
                KeyEvent.KEYCODE_GUIDE,
                KeyEvent.KEYCODE_INFO -> return true
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_SPACE,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_F,
                KeyEvent.KEYCODE_M,
                KeyEvent.KEYCODE_P -> if (!hasFocusableUi) return true
            }
        }

        // ─── Error message on screen: OK retries (its buttons can't take the focus from the video) ───
        if (state.status == PlayerStatus.ERROR && !isPanelOpen && !viewModel.areOsdButtonsFocused &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
        ) {
            viewModel.retry()
            return true
        }

        // ─── Fire TV Remote MENU / SETTINGS Button: toggle Playlist Manager ───
        if (event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_SETTINGS) {
            if (state.isPlaylistManagerVisible) {
                viewModel.closeOverlays()
            } else {
                viewModel.togglePlaylistManager()
            }
            return true
        }

        // ─── Fire TV Remote GUÍA Button: toggle EPG ───
        if (event.keyCode == KeyEvent.KEYCODE_GUIDE ||
            event.keyCode == 172 || // Standard Android KEYCODE_GUIDE
            event.keyCode == KeyEvent.KEYCODE_DVR ||
            event.keyCode == KeyEvent.KEYCODE_TV) {
            if (state.isQuickEpgVisible) {
                viewModel.closeOverlays()
            } else {
                viewModel.toggleQuickEpg()
            }
            return true
        }

        // ─── When Playlist Manager or the options panel is open ───
        if (state.isPlaylistManagerVisible || state.isOptionsVisible) {
            return when (event.keyCode) {
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE -> {
                    viewModel.closeOverlays()
                    backPressCount = 0
                    true
                }
                else -> false
            }
        }

        // ─── When Quick Channel List is open ───
        if (state.isQuickChannelListVisible) {
            return when (event.keyCode) {
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE -> {
                    viewModel.closeOverlays()
                    backPressCount = 0
                    true
                }
                else -> false
            }
        }

        // ─── When Quick EPG is open ───
        if (state.isQuickEpgVisible) {
            return when (event.keyCode) {
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE -> {
                    viewModel.closeOverlays()
                    backPressCount = 0
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_W,         // W = up in EPG
                KeyEvent.KEYCODE_S,         // S = down in EPG
                KeyEvent.KEYCODE_A,         // A = left in EPG
                KeyEvent.KEYCODE_D,         // D = right in EPG
                KeyEvent.KEYCODE_SPACE -> false  // Space = select in EPG
                else -> false
            }
        }

        // ─── When OSD is visible: allow D-pad / keyboard navigation to OSD buttons ───
        if (state.isOsdVisible) {
            return when (event.keyCode) {
                // CH+ / Page Up / + / ] → change channel even with OSD open (if buttons not focused)
                KeyEvent.KEYCODE_CHANNEL_UP,
                KeyEvent.KEYCODE_PAGE_UP,
                KeyEvent.KEYCODE_PLUS,
                KeyEvent.KEYCODE_NUMPAD_ADD,
                KeyEvent.KEYCODE_RIGHT_BRACKET -> {
                    viewModel.nextChannel()
                    true
                }

                // CH- / Page Down / - / [ → previous channel (if buttons not focused)
                KeyEvent.KEYCODE_CHANNEL_DOWN,
                KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_MINUS,
                KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
                KeyEvent.KEYCODE_LEFT_BRACKET -> {
                    viewModel.prevChannel()
                    true
                }

                // DPAD_UP / W: if buttons are focused, go back up to video; else next channel
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_W -> {
                    if (viewModel.areOsdButtonsFocused) {
                        viewModel.areOsdButtonsFocused = false
                        onDefocusOsdButtons()
                        viewModel.resetOsdTimer()
                        true
                    } else {
                        if (viewModel.dpadChannelSwitch) viewModel.nextChannel() else viewModel.resetOsdTimer()
                        true
                    }
                }

                // DPAD_DOWN / S: navigate DOWN to the OSD action buttons (Favoritos, Guía EPG, Gestionar Listas)
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_S -> {
                    if (!viewModel.areOsdButtonsFocused) {
                        viewModel.areOsdButtonsFocused = true
                        onFocusOsdButtons()
                        viewModel.resetOsdTimer()
                        true
                    } else {
                        viewModel.resetOsdTimer()
                        false // already on buttons, let Compose handle
                    }
                }

                // DPAD_LEFT / RIGHT / A / D / TAB
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_A,
                KeyEvent.KEYCODE_D,
                KeyEvent.KEYCODE_TAB -> {
                    viewModel.resetOsdTimer()
                    if (viewModel.areOsdButtonsFocused) {
                        false // pass to Compose focus system to move between buttons
                    } else {
                        if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_A) {
                            viewModel.hideOsd()
                            viewModel.toggleQuickChannelList()
                            true
                        } else {
                            viewModel.hideOsd()
                            viewModel.toggleQuickEpg()
                            true
                        }
                    }
                }

                // OK / Enter / Space:
                // If buttons are focused → activate focused button
                // If buttons are NOT focused (viewing OSD) → Open Channel List!
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_SPACE -> {
                    viewModel.resetOsdTimer()
                    if (viewModel.areOsdButtonsFocused) {
                        false // pass to Compose to click the focused button
                    } else {
                        // Second OK / OK while OSD is visible opens the channel list!
                        viewModel.hideOsd()
                        viewModel.toggleQuickChannelList()
                        true
                    }
                }

                // Back / Escape → close OSD
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_ESCAPE -> {
                    viewModel.hideOsd()
                    onDefocusOsdButtons()
                    viewModel.areOsdButtonsFocused = false
                    backPressCount = 0
                    true
                }

                // Info / I → close OSD
                KeyEvent.KEYCODE_INFO,
                KeyEvent.KEYCODE_I -> {
                    viewModel.hideOsd()
                    true
                }

                // Quick shortcuts while OSD is visible
                KeyEvent.KEYCODE_F -> {
                    viewModel.toggleFavorite()
                    true
                }
                KeyEvent.KEYCODE_M -> {
                    viewModel.toggleMute()
                    true
                }
                KeyEvent.KEYCODE_P,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    viewModel.togglePlayPause()
                    true
                }

                else -> {
                    viewModel.resetOsdTimer()
                    false
                }
            }
        }

        // ─── Full-screen TV mode (no overlay visible) ───
        // D-Pad zapping disabled in Settings → UP/DOWN only show the OSD (CH+/CH- keep working)
        if (!viewModel.dpadChannelSwitch &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
            viewModel.showOsd()
            return true
        }

        return when (event.keyCode) {

            // CH+ / DPAD_UP / W / Page Up / + / ] → Next channel (ascending)
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_CHANNEL_UP,
            KeyEvent.KEYCODE_W,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_PLUS,
            KeyEvent.KEYCODE_NUMPAD_ADD,
            KeyEvent.KEYCODE_RIGHT_BRACKET -> {
                viewModel.nextChannel()
                true
            }

            // CH- / DPAD_DOWN / S / Page Down / - / [ → Previous channel (descending)
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_CHANNEL_DOWN,
            KeyEvent.KEYCODE_S,
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_MINUS,
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
            KeyEvent.KEYCODE_LEFT_BRACKET -> {
                viewModel.prevChannel()
                true
            }

            // OK / Enter / Space: single = show OSD, double = open channel list
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_SPACE -> {
                val now = System.currentTimeMillis()
                if (now - lastOkTimestamp < DOUBLE_OK_WINDOW_MS) {
                    lastOkTimestamp = 0L
                    viewModel.hideOsd()
                    viewModel.toggleQuickChannelList()
                } else {
                    lastOkTimestamp = now
                    viewModel.showOsd()
                }
                true
            }

            // LEFT / A → Open channel list
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_A -> {
                viewModel.toggleQuickChannelList()
                true
            }

            // RIGHT / D → Open EPG
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_D -> {
                viewModel.toggleQuickEpg()
                true
            }

            // G / E → Open EPG guide
            KeyEvent.KEYCODE_G,
            KeyEvent.KEYCODE_E -> {
                viewModel.toggleQuickEpg()
                true
            }

            // L → Open channel list
            KeyEvent.KEYCODE_L -> {
                viewModel.toggleQuickChannelList()
                true
            }

            // INFO / I → Toggle OSD
            KeyEvent.KEYCODE_INFO,
            KeyEvent.KEYCODE_I -> {
                viewModel.toggleOsd()
                true
            }

            // F → Toggle favorite
            KeyEvent.KEYCODE_F -> {
                viewModel.toggleFavorite()
                true
            }

            // M → Toggle mute
            KeyEvent.KEYCODE_M -> {
                viewModel.toggleMute()
                true
            }

            // P / Play/Pause media keys
            KeyEvent.KEYCODE_P,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                viewModel.togglePlayPause()
                true
            }

            // BACK / Escape / Delete: 1st=close overlay, 2nd=exit app
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                val now = System.currentTimeMillis()

                if (viewModel.closeOverlays()) {
                    backPressCount = 0
                    lastBackTimestamp = now
                    return true
                }

                if (now - lastBackTimestamp > BACK_WINDOW_MS) {
                    backPressCount = 1
                } else {
                    backPressCount++
                }
                lastBackTimestamp = now

                if (backPressCount >= 2) {
                    backPressCount = 0
                    onNavigateBack()
                }
                true
            }

            else -> false
        }
    }
}
