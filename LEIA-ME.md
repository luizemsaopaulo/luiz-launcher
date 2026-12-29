# Luiz Launcher 1.8 — compilação e uso

## Uso
Na primeira abertura, permita a instalação de aplicativos quando necessário pelo Android. A Central de Atualizações fica em Todos os apps. Ela consulta o GitHub ao abrir; os downloads só iniciam quando solicitados, são conferidos e usam o instalador nativo do Android. O primeiro download do UniTV pelo favorito também oferece instalação com root quando disponível.

Segure OK ou MENU em um favorito para editar sua posição. UniTV e YouTube permanecem fixos. O limpador exige root e confirmação; limpar dados redefine logins e configurações. A proteção opcional é restrita ao firmware Allwinner validado.

## Compilação
No Windows, execute compilar.ps1 com JDK compatível, plataforma Android 35, build-tools 35.0.0 e a chave de assinatura local utilizada nas versões anteriores. O script gera Luiz Launcher 1.8.apk na pasta Luiz Launcher 1.8 da Área de Trabalho. Não publique a chave privada.
Depois, execute testar.ps1 para os testes da JVM (precisam de internet).

## Publicação
A release Latest precisa conter o APK com o nome exato LuizLauncher.apk. Aumente versionCode a cada nova versão e mantenha a assinatura da instalação anterior.
O catálogo da Central se atualiza sozinho: consulte CATALOGO-APPS.md. O fluxo do UniTV está em PUBLICAR-NOVA-VERSAO-UNITV.md.
