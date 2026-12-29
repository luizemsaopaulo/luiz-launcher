# Catálogo automático

**`apps.json` não se edita à mão.** Ele é escrito pelo GitHub Actions a partir das releases e dos próprios APKs.

## Publicar uma versão nova de um app que já existe
1. Aumente o `versionCode` e assine com a mesma chave de sempre.
2. Publique uma release com o APK. O nome da tag e do arquivo é livre, só com letras, números, ponto, hífen e sublinhado.
3. Pronto. Em cerca de 1 minuto as Launchers 1.8 já enxergam a versão nova.

Launcher: release normal marcada como **Latest**, com o arquivo `LuizLauncher.apk` (o link permanente depende disso).
UniTV: release no repositório `unitv-para-tv`, com o arquivo `UniTV.apk`.
Box Connect AI: release marcada como **pré-lançamento** em `luiz-launcher`, para não tirar da Launcher a marca de Latest.

As Launchers **1.7** só leem o catálogo principal. Uma versão nova do UniTV elas baixam pelo link fixo, como antes.

## Adicionar um aplicativo novo (sem recompilar a Launcher)
Edite `catalogo/autorizados.json` e acrescente:

```json
{
  "name": "Nome na tela",
  "package": "com.exemplo.app",
  "repo": "luizemsaopaulo/REPOSITORIO",
  "certificate_sha256": "SHA-256 do certificado (apksigner verify --print-certs APP.apk)",
  "prerelease": false,
  "enabled": true
}
```

- `prerelease: true` aceita também releases marcadas como pré-lançamento.
- `icone` (opcional): caminho de um PNG neste repositório, para apps com ícone vetorial.
- App em **outro repositório**: copie `catalogo/modelo-outro-repo.yml` para `.github/workflows/catalogo.yml` dele.
- O app precisa aparecer entre os aplicativos do Android (ter ícone na lista) para a Launcher reconhecê-lo no Android 11 ou mais novo.

Para remover, apague a entrada ou use `"enabled": false`.

## Como funciona
- `.github/workflows/catalogo.yml` roda a cada release deste repositório, a cada mudança em `autorizados.json` e periodicamente (o GitHub pode atrasar bastante a verificação periódica).
- `catalogo/gerar_catalogo.py` baixa cada APK novo e lê dele pacote, versão, Android mínimo, processadores, ícone e assinatura. Mede tamanho e SHA-256.
- Vale o maior `versionCode` do pacote com a assinatura autorizada. APK com assinatura diferente ou pacote não autorizado é ignorado e aparece no resumo da execução, na aba **Actions**.
- Em erro de rede ou de ferramenta, a execução falha e o catálogo publicado fica como estava.
- `unitv-para-tv` gera o próprio `apps.json` na hora da release. A Launcher 1.8 o lê quando percebe uma tag nova.

## Se uma versão não aparecer
Abra a aba **Actions**, veja a última execução de **Atualizar catalogo** e, se precisar, use **Run workflow**. Pelo PC: `gh workflow run catalogo.yml -R luizemsaopaulo/luiz-launcher`.
