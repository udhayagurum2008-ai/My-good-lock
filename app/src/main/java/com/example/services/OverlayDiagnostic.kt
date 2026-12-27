package com.example.services

import com.example.data.model.GestureSide

/**
 * Live diagnostic status emitted by SidePanelOverlayController so users can instantly verify
 * handle attachment, permission state, screen suspension, or WindowManager errors.
 */
sealed class OverlayDiagnostic {
    data object Disabled : OverlayDiagnostic()
    data object Paused : OverlayDiagnostic()
    data object MissingOverlayPermission : OverlayDiagnostic()
    data object ScreenOff : OverlayDiagnostic()
    data class HandleAttached(val side: GestureSide, val yPx: Int) : OverlayDiagnostic()
    data object PanelOpen : OverlayDiagnostic()
    data class Error(val reason: String) : OverlayDiagnostic()
}
