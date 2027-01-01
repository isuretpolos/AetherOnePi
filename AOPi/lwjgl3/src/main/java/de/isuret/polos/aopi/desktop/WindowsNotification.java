package de.isuret.polos.aopi.desktop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/** Give the portable JAR its own Windows notification identity, independent of javaw.exe. */
final class WindowsNotification {

    private static final String SHOW_TOAST = """
            $ErrorActionPreference = 'Stop'
            $appId = 'AetherOnePi.Broadcaster'
            $key = [Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Software\\Classes\\AppUserModelId\\' + $appId)
            try {
                $key.SetValue('DisplayName', 'AOPi Broadcaster')
                $key.SetValue('IconUri', $env:AOPI_NOTIFICATION_ICON)
            } finally {
                $key.Dispose()
            }
            $manager = [Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime]
            $template = [Windows.UI.Notifications.ToastTemplateType, Windows.UI.Notifications, ContentType = WindowsRuntime]
            $xml = $manager::GetTemplateContent($template::ToastText02)
            $text = $xml.GetElementsByTagName('text')
            $text.Item(0).InnerText = 'AetherOnePi'
            $text.Item(1).InnerText = $env:AOPI_NOTIFICATION_MESSAGE
            $toast = [Windows.UI.Notifications.ToastNotification, Windows.UI.Notifications, ContentType = WindowsRuntime]::new($xml)
            $manager::CreateToastNotifier($appId).Show($toast)
            """;

    private WindowsNotification() {
    }

    static boolean show(String message) {
        try {
            Path icon = Path.of(System.getenv("LOCALAPPDATA"), "AetherOnePi", "aetherOnePi.png");
            if (!Files.isRegularFile(icon)) {
                Files.createDirectories(icon.getParent());
                try (var input = DesktopIcons.class.getResourceAsStream("/" + DesktopIcons.APPLICATION_ICON)) {
                    if (input == null) {
                        return false;
                    }
                    Files.copy(input, icon);
                }
            }
            Path shell = Path.of(System.getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
            ProcessBuilder builder = new ProcessBuilder(shell.toString(), "-NoProfile", "-NonInteractive",
                    "-WindowStyle", "Hidden", "-Command", SHOW_TOAST);
            builder.environment().put("AOPI_NOTIFICATION_ICON", icon.toString());
            builder.environment().put("AOPI_NOTIFICATION_MESSAGE", message);
            builder.redirectError(ProcessBuilder.Redirect.INHERIT);
            Process process = builder.start();
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException | RuntimeException exception) {
            System.err.println("Windows notification unavailable: " + exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        return false;
    }
}
