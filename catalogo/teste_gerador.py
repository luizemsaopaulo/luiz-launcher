"""Regras de escolha do catalogo, sem internet."""
import copy, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gerar_catalogo as g

BOA, MA = "a" * 64, "b" * 64
REPO = "luizemsaopaulo/r"
APP1 = {"name": "Um", "package": "x.um", "repo": REPO, "certificate_sha256": BOA, "prerelease": False}
APP2 = {"name": "Dois", "package": "x.dois", "repo": REPO, "certificate_sha256": BOA, "prerelease": True}


def apk(pacote, vc, cert=BOA, pre=False, quando="2026-01-01T00:00:00Z", abis=(), nome=None, **k):
    d = dict(package=pacote, versionCode=vc, versionName=f"{vc}.0", certs=[cert], abis=list(abis), size=1, sha256="c" * 64, minSdk=21, maxSdk=0, **k)
    return {"url": f"https://github.com/{REPO}/releases/download/t{vc}/{nome or 'app.apk'}", "publicado": quando, "prerelease": pre, "dados": d}


def igual(nome, a, b):
    print(("OK    " if a == b else "FALHA ") + nome)
    if a != b:
        print("   obtido:", a, "esperado:", b)
        igual.falhas += 1


igual.falhas = 0
vc = lambda c: c and c["dados"]["versionCode"]
igual("dois apps no mesmo repositorio nao se misturam", (vc(g.escolher(APP1, [apk("x.um", 3), apk("x.dois", 9)])), vc(g.escolher(APP2, [apk("x.um", 3), apk("x.dois", 9)]))), (3, 9))
igual("vale o versionCode, nao a data", vc(g.escolher(APP1, [apk("x.um", 5), apk("x.um", 4, quando="2026-09-09T00:00:00Z")])), 5)
igual("assinatura trocada e ignorada", vc(g.escolher(APP1, [apk("x.um", 5), apk("x.um", 99, cert=MA)])), 5)
igual("so assinatura errada = indisponivel", g.escolher(APP1, [apk("x.um", 99, cert=MA)]), None)
dupla = apk("x.um", 99); dupla["dados"]["certs"] = [BOA, MA]
igual("assinante extra e recusado", g.escolher(APP1, [dupla]), None)
igual("pre-lancamento so entra quando autorizado", (vc(g.escolher(APP1, [apk("x.um", 5), apk("x.um", 6, pre=True)])), vc(g.escolher(APP2, [apk("x.dois", 5), apk("x.dois", 6, pre=True)]))), (5, 6))
igual("APK com erro e ignorado", vc(g.escolher(APP1, [apk("x.um", 5), apk("x.um", 7, erro="x")])), 5)
igual("empate prefere o que roda em 32 bits", g.escolher(APP1, [apk("x.um", 5, abis=["arm64-v8a"], nome="a.apk"), apk("x.um", 5, abis=["armeabi-v7a"], nome="b.apk")])["url"][-5:], "b.apk")
cat = g.montar([dict(APP1, package="br.luiz.launcher"), APP2, dict(APP1, package="x.nada")], {REPO: [apk("br.luiz.launcher", 11), apk("x.dois", 2)]}, {REPO: ["t"]})
igual("formato da 1.7 sem a propria Launcher", [a["package"] for a in cat["apps"]], ["x.dois"])
igual("app sem release fica indisponivel", [a["available"] for a in cat["catalogo"]], [True, True, False])
for nome, ruim in {"repo de fora": {"repo": "outro/r"}, "pacote invalido": {"package": "x"}, "certificado invalido": {"certificate_sha256": "zz"}}.items():
    try:
        g.validar([dict(copy.deepcopy(APP1), **ruim)]); igual(nome + " recusado", "aceito", "recusado")
    except SystemExit:
        igual(nome + " recusado", 1, 1)
igual("apksigner antigo e novo", (g.certificados("Signer #1 certificate SHA-256 digest: " + BOA), g.certificados("Verifies\nV2 Signer: certificate SHA-256 digest: " + BOA + "\nV3 Signer: certificate SHA-256 digest: " + BOA + "\nSource Stamp Signer certificate SHA-256 digest: " + MA)), ([BOA], [BOA]))
igual("link com espaco recusado", bool(g.RE_URL.fullmatch("https://github.com/luizemsaopaulo/r/releases/download/v 1/a.apk")), False)
sys.exit(1 if igual.falhas else 0)
