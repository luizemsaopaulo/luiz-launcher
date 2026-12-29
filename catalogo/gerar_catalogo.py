#!/usr/bin/env python3
"""Gera apps.json a partir das releases do GitHub, lendo os dados de dentro de cada APK.

Roda no GitHub Actions (.github/workflows/catalogo.yml). Nada e deduzido do nome do arquivo ou da tag:
pacote, versionName, versionCode, Android minimo, processadores e icone vem do proprio APK (aapt);
a assinatura vem do apksigner; tamanho e SHA-256 sao medidos no arquivo baixado.
Em qualquer erro de rede ou de ferramenta o script para SEM alterar o catalogo publicado.
"""
import glob, hashlib, io, json, os, re, subprocess, sys, tempfile, urllib.error, urllib.parse, urllib.request, zipfile

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RAIZ = os.path.abspath(os.environ.get("SAIDA") or BASE)  # onde gravar
SO_REPO = os.environ.get("SO_REPO", "")  # um repositorio gerando o catalogo dele mesmo (modelo-outro-repo.yml)
DONO = "luizemsaopaulo"
RE_PACOTE = re.compile(r"[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+")
RE_REPO = re.compile(DONO + r"/[A-Za-z0-9_.-]+")
# O mesmo formato que a Launcher aceita (tag e arquivo sem caracteres especiais).
RE_URL = re.compile(r"https://github\.com/" + DONO + r"/[A-Za-z0-9_.-]+/releases/download/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+\.apk")
LIMITE_APK = 512 * 1024 * 1024
API = os.environ.get("GITHUB_API_URL", "https://api.github.com")
ANALISE = 2  # aumente para reanalisar todos os APKs


def http(url, aceita="application/vnd.github+json"):
    req = urllib.request.Request(url, headers={"Accept": aceita, "User-Agent": "catalogo-luiz-launcher"})
    token = os.environ.get("GITHUB_TOKEN")
    if token and url.startswith(API + "/"):
        req.add_unredirected_header("Authorization", "Bearer " + token)
    return urllib.request.urlopen(req, timeout=60)


def releases(repo):
    todas, pagina = [], 1
    while True:
        with http(f"{API}/repos/{repo}/releases?per_page=100&page={pagina}") as r:
            lote = json.load(r)
        todas += lote
        if len(lote) < 100:
            return [x for x in todas if not x["draft"]]
        pagina += 1


def tags(repo):
    """Todas as tags do repositorio: a Launcher compara para perceber uma publicacao que ainda nao entrou no catalogo."""
    nomes, pagina = [], 1
    while True:
        with http(f"{API}/repos/{repo}/tags?per_page=100&page={pagina}") as r:
            lote = json.load(r)
        nomes += [t["name"] for t in lote]
        if len(lote) < 100:
            return sorted(nomes)
        pagina += 1


def ferramenta(nome):
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    for ext in ("", ".bat", ".exe"):
        achadas = [p for p in glob.glob(os.path.join(sdk, "build-tools", "*", nome + ext)) if "-" not in os.path.basename(os.path.dirname(p))]
        if achadas:
            return max(achadas, key=lambda p: [int(n) for n in re.findall(r"\d+", os.path.basename(os.path.dirname(p)))])
    raise SystemExit("ferramenta do Android nao encontrada: " + nome)


def rodar(*cmd):
    p = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return p.returncode, p.stdout, p.stderr


def certificados(saida):
    """'Signer #1 certificate SHA-256 digest: x' (antigo) ou 'V2 Signer: certificate SHA-256 digest: x' (novo)."""
    return sorted(set(re.findall(r"^(?!Source Stamp).*Signer.*certificate SHA-256 digest: ([0-9a-f]{64})", saida, re.M)))


def analisar(caminho):
    """Dados reais do APK. {'erro': motivo} quando o arquivo nao serve."""
    h = hashlib.sha256()
    with open(caminho, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    dados = {"sha256": h.hexdigest(), "size": os.path.getsize(caminho)}
    cod, saida, erro = rodar(ferramenta("aapt"), "dump", "badging", caminho)
    m = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'", saida, re.M)
    if not m:
        return dict(dados, erro="nao e um APK valido")
    dados.update(package=m[1], versionCode=int(m[2]), versionName=m[3])
    s = re.search(r"^(?:min)?[sS]dkVersion:'(\d+)'", saida, re.M)
    x = re.search(r"^maxSdkVersion:'(\d+)'", saida, re.M)
    dados["minSdk"] = int(s[1]) if s else 1
    dados["maxSdk"] = int(x[1]) if x else 0
    with zipfile.ZipFile(caminho) as z:
        dados["abis"] = sorted({n.split("/")[1] for n in z.namelist() if n.startswith("lib/") and n.count("/") >= 2})
    icones = {int(d): p for d, p in re.findall(r"^application-icon-(\d+):'([^']+)'", saida, re.M)}
    bons = {d: p for d, p in icones.items() if d <= 640 and p.lower().endswith((".png", ".webp"))}
    dados["icone"] = bons[min(bons, key=lambda d: abs(d - 320))] if bons else ""
    cod, saida, erro = rodar(ferramenta("apksigner"), "verify", "--print-certs", caminho)
    if cod != 0:
        return dict(dados, erro="assinatura do APK invalida")
    dados["certs"] = certificados(saida)
    if not dados["certs"]:  # assinatura valida, mas saida desconhecida: ferramenta mudou. Para sem mexer no catalogo.
        raise SystemExit("nao entendi a saida do apksigner:\n" + saida[:2000])
    return dados


def salvar_icone(caminho_apk, interno, destino):
    from PIL import Image
    with zipfile.ZipFile(caminho_apk) as z:
        im = Image.open(io.BytesIO(z.read(interno))).convert("RGBA")
    im.thumbnail((144, 144), Image.LANCZOS)
    os.makedirs(os.path.dirname(destino), exist_ok=True)
    im.save(destino, "PNG", optimize=True)


def carregar(caminho, padrao):
    try:
        with open(caminho, encoding="utf-8-sig") as f:
            return json.load(f)
    except FileNotFoundError:
        return padrao


def validar(autorizados):
    vistos = set()
    for a in autorizados:
        p = a.get("package", "")
        if not a.get("name", "").strip() or len(a["name"]) > 60:
            raise SystemExit("autorizados.json: nome invalido em " + p)
        if not RE_PACOTE.fullmatch(p) or p in vistos:
            raise SystemExit("autorizados.json: pacote invalido ou repetido: " + p)
        if not RE_REPO.fullmatch(a.get("repo", "")):
            raise SystemExit("autorizados.json: repo precisa ser " + DONO + "/NOME em " + p)
        if not re.fullmatch(r"[0-9a-f]{64}", a.get("certificate_sha256", "").lower()):
            raise SystemExit("autorizados.json: certificate_sha256 invalido em " + p)
        vistos.add(p)


def escolher(app, candidatos):
    """Maior versionCode do pacote com a assinatura autorizada. Empate: o que roda em 32 bits, depois o mais novo."""
    bons = [c for c in candidatos if not c["dados"].get("erro") and c["dados"]["package"] == app["package"]
            and c["dados"]["certs"] == [app["certificate_sha256"].lower()]
            and (app.get("prerelease", False) or not c["prerelease"])]
    return max(bons, key=lambda c: (c["dados"]["versionCode"], not c["dados"]["abis"] or "armeabi-v7a" in c["dados"]["abis"],
                                    len(c["dados"]["abis"]), c["publicado"], -len(c["url"])), default=None)


def montar(autorizados, candidatos, fontes, icone=lambda app, c: ("", "")):
    completos, antigos = [], []
    for a in autorizados:
        base = {"name": a["name"].strip(), "package": a["package"], "certificate_sha256": a["certificate_sha256"].lower()}
        c = escolher(a, candidatos.get(a["repo"], []))
        if c is None:
            completos.append(dict(base, available=False))
            continue
        d = c["dados"]
        img, img_sha = icone(a, c)
        completos.append(dict(base, available=True, versionName=d["versionName"], versionCode=d["versionCode"], url=c["url"],
                              publishedAt=c["publicado"], size=d["size"], sha256=d["sha256"], minSdk=d["minSdk"], maxSdk=d["maxSdk"],
                              abis=d["abis"], icon=img, icon_sha256=img_sha))
        # Launchers 1.7 so entendem o campo "apps", sem a propria Launcher e sem o UniTV (recusam o catalogo se vierem).
        if a["package"] not in ("br.luiz.launcher", "com.global.unitviptv"):
            antigos.append({"name": base["name"] + " " + d["versionName"], "package": a["package"], "url": c["url"],
                            "certificate_sha256": base["certificate_sha256"], "enabled": True})
    return {"schema": 2, "catalogo": completos, "fontes": fontes, "apps": antigos}


def main():
    autorizados = carregar(os.path.join(BASE, "catalogo", "autorizados.json"), {"apps": []})["apps"]
    autorizados = [a for a in autorizados if a.get("enabled", True) and SO_REPO in ("", a["repo"])]
    if not autorizados:
        raise SystemExit("nenhum aplicativo autorizado para " + SO_REPO)
    validar(autorizados)
    arq_cache = os.path.join(RAIZ, "catalogo", "analisados.json")
    cache = carregar(arq_cache, {})
    novo_cache, candidatos, fontes, recusados = {}, {}, {}, []
    tmp = tempfile.mkdtemp()
    baixados = {}

    def baixar(url, chave):
        if chave not in baixados:
            destino = os.path.join(tmp, chave + ".apk")
            with http(url, "application/octet-stream") as r, open(destino, "wb") as f:
                total = 0
                for b in iter(lambda: r.read(1 << 20), b""):
                    total += len(b)
                    if total > LIMITE_APK:
                        raise SystemExit("APK acima do limite: " + url)
                    f.write(b)
            baixados[chave] = destino
        return baixados[chave]

    for repo in sorted({a["repo"] for a in autorizados}):
        fontes[repo] = tags(repo)
        lista = candidatos[repo] = []
        for rel in releases(repo):
            for asset in rel["assets"]:
                url = asset["browser_download_url"]
                if not asset["name"].lower().endswith(".apk") or asset["state"] != "uploaded":
                    continue
                if not RE_URL.fullmatch(url) or asset["size"] > LIMITE_APK:
                    recusados.append((rel["tag_name"], asset["name"], "link ou tamanho fora do padrao"))
                    continue
                chave, marca = str(asset["id"]), f"{ANALISE}|{asset['updated_at']}|{asset['size']}"
                dados = cache.get(chave)
                if not dados or dados.get("marca") != marca:
                    arq = baixar(url, chave)
                    dados = dict(analisar(arq), marca=marca)
                    if dados["size"] != asset["size"]:
                        raise SystemExit("download incompleto: " + url)
                    publicado_sha = (asset.get("digest") or "").replace("sha256:", "")
                    if publicado_sha and publicado_sha != dados["sha256"]:
                        raise SystemExit("SHA-256 diferente do informado pelo GitHub: " + url)
                novo_cache[chave] = dados
                lista.append({"url": url, "publicado": rel["published_at"], "prerelease": rel["prerelease"], "dados": dados, "chave": chave})
                if dados.get("erro"):
                    recusados.append((rel["tag_name"], asset["name"], dados["erro"]))
                else:
                    dono = [a for a in autorizados if a["package"] == dados["package"] and a["repo"] == repo]
                    if not dono:
                        recusados.append((rel["tag_name"], asset["name"], "pacote nao autorizado: " + dados["package"]))
                    elif dados["certs"] != [dono[0]["certificate_sha256"].lower()]:
                        recusados.append((rel["tag_name"], asset["name"], "ASSINATURA DIFERENTE da autorizada: " + ",".join(dados["certs"])))

    def icone(app, c):
        rel = f"catalogo/icones/{app['package']}.png"
        destino, origem = os.path.join(RAIZ, rel), destino_origem.get(app["package"])
        atual = f"{c['dados']['sha256']}"
        if app.get("icone"):  # icone manual, para apps cujo icone e vetorial
            rel, destino = app["icone"], os.path.join(RAIZ, app["icone"])
        elif not c["dados"]["icone"]:
            return "", ""
        elif origem != atual or not os.path.exists(destino):
            salvar_icone(baixar(c["url"], c["chave"]), c["dados"]["icone"], destino)
        if not os.path.exists(destino):
            return "", ""
        with open(destino, "rb") as f:
            return rel, hashlib.sha256(f.read()).hexdigest()

    arq_catalogo = os.path.join(RAIZ, "apps.json")
    anterior = carregar(arq_catalogo, {})
    destino_origem = {a["package"]: a.get("sha256") for a in anterior.get("catalogo", [])}
    novo = montar(autorizados, candidatos, fontes, icone)

    mudou = {k: anterior.get(k) for k in novo} != novo
    if mudou:
        from datetime import datetime, timezone
        novo = {"schema": 2, "revision": int(anterior.get("revision", 0)) + 1,
                "updatedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"), **{k: v for k, v in novo.items() if k != "schema"}}
        with open(arq_catalogo, "w", encoding="utf-8", newline="\n") as f:
            json.dump(novo, f, ensure_ascii=False, indent=2)
            f.write("\n")
    if novo_cache != cache:
        os.makedirs(os.path.dirname(arq_cache), exist_ok=True)
        with open(arq_cache, "w", encoding="utf-8", newline="\n") as f:
            json.dump(novo_cache, f, ensure_ascii=False, indent=1, sort_keys=True)
            f.write("\n")

    linhas = ["## Catalogo " + ("ATUALIZADO" if mudou else "sem mudancas"), "", "| App | Versao | versionCode | Arquivo |", "|---|---|---|---|"]
    for a in novo["catalogo"]:
        linhas.append(f"| {a['name']} | {a.get('versionName', 'INDISPONIVEL')} | {a.get('versionCode', '-')} | {a.get('url', '-')} |")
    if recusados:
        linhas += ["", "### APKs ignorados", ""] + [f"- {t} / {n}: {m}" for t, n, m in recusados]
    print("\n".join(linhas))
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as f:
            f.write("\n".join(linhas) + "\n")
    for t, n, m in recusados:
        if "ASSINATURA" in m or "invalid" in m:
            print(f"::warning::{t} / {n}: {m}")


if __name__ == "__main__":
    main()
