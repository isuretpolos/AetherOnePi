package de.isuret.polos.aopi.ui;

import de.isuret.polos.aopi.broadcast.BroadcastService;
import de.isuret.polos.aopi.broadcast.BroadcastVisual;

/** The desktop module owns native position, fullscreen, and maximize operations. */
public interface WindowModeController {

    boolean toggle();

    boolean restoreWindow();

    void capture();

    void updateBroadcastWindows(BroadcastService service, BroadcastVisual visual);

    void closeBroadcastWindows();

    boolean showNotification(String message);
}
