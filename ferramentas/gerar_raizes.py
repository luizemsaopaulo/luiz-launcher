"""Gera src/Raizes.java a partir de um pacote PEM de autoridades (padrao: o do Git para Windows).
So entram as raizes desta lista, conferidas pelo SHA-256 oficial."""
import base64, hashlib, os, re, sys
RAIZES = [
    ("isrg-root-x1", "96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6", "2035-06-04"),
    ("isrg-root-x2", "69729b8e15a86efc177a57afb7171dfc64add28c2fca8cf1507e34453ccb1470", "2040-09-17"),
    ("usertrust-rsa", "e793c9b02fd8aa13e21c31228accb08119643b749c898964b1746d46c3d4cbd2", "2038-01-18"),
    ("usertrust-ecc", "4ff460d54b9c86dabfbcfc5712e0400d2bed3fbc4d4fbdaa86e06adcd2a9ad7a", "2038-01-18"),
    ("sectigo-r46", "7bb647a62aeeac88bf257aa522d01ffea395e0ab45c73f93f65654ec38f25a06", "2046-03-21"),
    ("sectigo-e46", "c90f26f0fb1b4018b22227519b5ca2b53e2ca5b3be5cf18efe1bef47380c5383", "2046-03-21"),
    ("digicert-g2", "cb3ccbb76031e5e0138f8dd39a23f9de47ffc35e43c1144cea27d46a5ab1cb5f", "2038-01-15"),
]
pacote = sys.argv[1] if len(sys.argv) > 1 else r"C:\Program Files\Git\usr\ssl\certs\ca-bundle.crt"
if not os.path.exists(pacote):
    pacote = r"C:\Program Files\Git\ucrt64\etc\ssl\certs\ca-bundle.crt"
certs = {}
for b in re.findall(r"-----BEGIN CERTIFICATE-----(.*?)-----END CERTIFICATE-----", open(pacote, encoding="utf-8").read(), re.S):
    b = re.sub(r"\s", "", b)
    certs[hashlib.sha256(base64.b64decode(b)).hexdigest()] = b
s = "package br.luiz.launcher;\n\n/** GERADO por ferramentas/gerar_raizes.py. Raizes publicas usadas pelo GitHub; o Android 7.0 e anteriores nao trazem as atuais. */\nfinal class Raizes {\n    private Raizes() {}\n    /** { nome, SHA-256 do certificado, validade, certificado em base64 } */\n    static final String[][] TODAS = {\n"
for nome, sha, fim in RAIZES:
    b = certs[sha]
    s += f'        {{ "{nome}", "{sha}", "{fim}",\n' + " +\n".join(f'            "{b[i:i + 120]}"' for i in range(0, len(b), 120)) + " },\n"
open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "Raizes.java"), "w", encoding="utf-8", newline="\n").write(s + "    };\n}\n")
print(len(RAIZES), "raizes gravadas")
