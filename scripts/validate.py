"""Verificações locais para a publicação do projeto e da página em docs/."""

import re
import subprocess
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"


def version(module):
    path = ROOT / module / "build.gradle"
    source = path.read_text(encoding="utf-8")
    if re.findall(r"""^\s*applicationId\s+["']([^"']+)["']""", source, re.M) != ["br.com.gdantas.monitor"]:
        raise SystemExit(f"Pacote de distribuição incorreto em {module}.")
    code = re.findall(r"^\s*versionCode\s+(\d+)\b", source, re.M)
    name = re.findall(r"""^\s*versionName\s+["']([^"']+)["']""", source, re.M)
    if len(code) != 1 or len(name) != 1:
        raise SystemExit(f"Confira versionCode e versionName em {module}/build.gradle.")
    return int(code[0]), name[0]


class Page(HTMLParser):
    def __init__(self):
        super().__init__()
        self.ids = set()
        self.links = []

    def handle_starttag(self, tag, attrs):
        for key, value in attrs:
            if key == "id":
                self.ids.add(value)
            elif key in ("href", "src", "poster") and value:
                self.links.append(value)
            elif key == "srcset" and value and not value.startswith("data:"):
                self.links.extend(item.split()[0] for item in value.split(",") if item.strip())


def check_page(release):
    index = DOCS / "index.html"
    if not index.is_file():
        raise SystemExit("Falta a página docs/index.html.")
    page = Page()
    page.feed(index.read_text(encoding="utf-8"))
    page.close()
    base = f"https://github.com/gabriel-dantas98/3dantas-monitor/releases/download/v{release}/"
    for name in ("3dantas-Android.apk", "3dantas-WearOS.apk", "3dantas.owl"):
        if base + name not in page.links:
            raise SystemExit(f"Confira a versão de {name} na página.")
    for link in page.links:
        url = urlsplit(link)
        if url.scheme or url.netloc:
            continue
        target = (DOCS / unquote(url.path)).resolve()
        if target.is_dir():
            target /= "index.html"
        if DOCS not in target.parents or not target.is_file():
            raise SystemExit(f"Link local inválido em docs/index.html → {link}")
        if target == index and url.fragment and unquote(url.fragment) not in page.ids:
            raise SystemExit(f"Âncora ausente em docs/index.html → {link}")


def check_files():
    files = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT)
    forbidden = {".gradle", "build", "dist", "local.properties", "key.properties",
                 "keystore.properties", "google-services.json", "__pycache__"}
    extensions = {".jks", ".keystore", ".p12", ".pem", ".key", ".pass",
                  ".apk", ".aab", ".idsig", ".class", ".dex"}
    secret = re.compile(
        rb"-----BEGIN [A-Z ]*PRIVATE KEY-----|gh[pousr]_[a-zA-Z0-9]{36}|github_pat_[a-zA-Z0-9_]{80,}"
    )
    for name in files.decode().split("\0"):
        if not name:
            continue
        path = ROOT / name
        if (forbidden.intersection(Path(name).parts) or path.name.startswith(".env")
                or path.suffix.lower() in extensions):
            raise SystemExit(f"Remova o arquivo local do Git → {name}")
        if path.is_file() and not path.is_symlink() and secret.search(path.read_bytes()):
            raise SystemExit(f"Possível chave privada ou token em {name}.")


if __name__ == "__main__":
    watch, phone = version("app"), version("phone")
    if watch != phone:
        raise SystemExit(f"Versões diferentes no relógio {watch} e no celular {phone}.")
    if not (ROOT / "AGENTS.md").is_file() or not any((ROOT / ".agents").rglob("*.md")):
        raise SystemExit("Mantenha AGENTS.md e as instruções em .agents/ na raiz.")
    check_files()
    if 'a.package == "br.com.gdantas.monitor"' not in (ROOT / "oma/3dantas.owl").read_text():
        raise SystemExit("Confira o pacote de distribuição no cartão do Oma.")
    check_page(watch[1])
    print(f"Projeto e página verificados para a versão {watch[1]} ({watch[0]}).")
