# Luiz Launcher 1.7 - catalogo de aplicativos

A Central de Atualizacoes consulta apps.json somente ao abrir o icone. Launcher e UniTV permanecem fixos e mantem os fluxos originais; os demais aparecem na ordem do arquivo, sem recompilar.

Para cadastrar um aplicativo, publique o APK autorizado em GitHub Releases de um repositorio de luizemsaopaulo e inclua no array apps uma entrada com os campos:
- name: nome visivel
- package: identificador Android do aplicativo
- url: HTTPS de uma release, por exemplo https://github.com/luizemsaopaulo/REPO/releases/latest/download/ARQUIVO.apk
- certificate_sha256: SHA-256 de 64 digitos do certificado signatario (apksigner verify --print-certs ARQUIVO.apk)
- enabled: true para exibir; false para ocultar

Use JSON valido. Nao coloque chaves ou senhas no arquivo. Para remover um app adicional, remova a entrada ou defina enabled como false. O catalogo suporta ate 60 apps. O aplicativo confere pacote, certificado, compatibilidade e, quando visivel, a versao instalada. O Android sempre confirma a instalacao de apps adicionais; eles nao usam root. APKs acima de 512 MiB sao recusados.

Se o catalogo nao abrir ou estiver invalido, a Central mostra os dois aplicativos originais. A consulta nao instala nem baixa APKs automaticamente. A lista pode demorar alguns minutos para refletir edicoes do GitHub.