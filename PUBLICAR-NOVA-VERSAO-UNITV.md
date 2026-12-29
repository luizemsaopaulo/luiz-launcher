# Como publicar uma nova versão do UniTV sem mexer no Luiz Launcher

> **Desde a 1.8:** ao publicar a release, o GitHub atualiza o catálogo sozinho e a Central mostra a versão nova. As regras abaixo continuam valendo.

O Luiz Launcher baixa o UniTV sempre deste endereço fixo:

    https://github.com/luizemsaopaulo/unitv-para-tv/releases/latest/download/UniTV.apk

O GitHub manda esse endereço para o arquivo **UniTV.apk** da release marcada como **Latest** (a mais recente que não é rascunho nem pré-lançamento). Por isso, quando você publica uma release nova com um arquivo chamado exatamente `UniTV.apk`, todos os Launchers passam a baixar a versão nova no próximo clique, sem recompilar nem atualizar o Launcher.

## Regras que não podem falhar

1. O arquivo precisa se chamar exatamente `UniTV.apk` (maiúsculas e minúsculas contam).
2. A release precisa ser publicada (não rascunho) e não pode estar marcada como pré-lançamento.
3. O APK precisa ser o UniTV oficial, assinado pelo mesmo desenvolvedor (certificado SHA-256 `0fd3d983…b2a7`). O Launcher recusa qualquer APK com outra assinatura ou outro pacote. Se o desenvolvedor do UniTV trocar a chave um dia, será preciso lançar um Launcher novo com o novo certificado.
4. Não apague as releases antigas: links antigos (como `UniTV_4.22.0.apk`) continuam funcionando para quem já os usa.

## Pelo site do GitHub

1. Abra o repositório **unitv-para-tv** > **Releases** > **Draft a new release**.
2. Em **Choose a tag**, crie a tag da versão, por exemplo `v4.23.0`.
3. Título: `UniTV 4.23.0 - TV`.
4. Arraste dois arquivos: `UniTV_4.23.0.apk` (nome com versão, opcional) e uma cópia idêntica com o nome `UniTV.apk` (obrigatória).
5. Deixe marcado **Set as the latest release** e desmarcado **Set as a pre-release**.
6. Clique em **Publish release**.

## Pelo terminal do PC (gh já está conectado à sua conta)

```powershell
cd "C:\caminho\da\pasta\do\apk"
Copy-Item UniTV_4.23.0.apk UniTV.apk
gh release create v4.23.0 UniTV.apk UniTV_4.23.0.apk -R luizemsaopaulo/unitv-para-tv --title "UniTV 4.23.0 - TV" --latest
```

Para acrescentar o `UniTV.apk` a uma release que já existe (foi o que fizemos na v4.22.0):

```powershell
gh release upload v4.22.0 UniTV.apk -R luizemsaopaulo/unitv-para-tv
```

## Conferir se o link aponta para a versão nova

```powershell
curl.exe -sIL https://github.com/luizemsaopaulo/unitv-para-tv/releases/latest/download/UniTV.apk | Select-String "HTTP/|location|content-length"
```

A primeira linha `location:` deve mostrar `/releases/download/v4.23.0/UniTV.apk` e a última resposta deve ser `200` com o tamanho do APK novo. Se aparecer `404`, falta o arquivo `UniTV.apk` na release Latest.

## Se algo der errado

- Release publicada sem o `UniTV.apk`: o Launcher mostra "O arquivo UniTV.apk não foi encontrado no GitHub". Basta enviar o arquivo à release com `gh release upload`.
- Publicou um APK errado: apague só o asset `UniTV.apk` dessa release e envie o certo. O Launcher já recusa APKs com outra assinatura, então ninguém instala um arquivo estranho.
- Quer voltar para a versão anterior: marque a release antiga como **Latest** no site do GitHub.
