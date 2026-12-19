"""Open this widget locally on the sole USB phone running Oma Launcher."""
from pathlib import Path
import base64
import subprocess
import zlib


def widget_uri(source):
    encoded = base64.urlsafe_b64encode(zlib.compress(source, 9)[2:-4]).decode().rstrip("=")
    return "https://simonschubert.github.io/omarchy-widgets/w#owl1." + encoded


def main():
    source = Path(__file__).with_name("3dantas.owl").read_bytes()
    # A package-specific intent keeps the source in the launcher and out of the browser.
    subprocess.run(["adb", "-d", "shell", "am", "start", "-W", "-a",
                    "android.intent.action.VIEW", "-d", widget_uri(source),
                    "-p", "dev.omalauncher"], check=True)


if __name__ == "__main__":
    main()
