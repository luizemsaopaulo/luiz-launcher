# Luiz Launcher 1.8 (versionCode 11)

## Central de Atualizações
- Cada abertura (e cada toque em **Verificar novamente**) consulta o GitHub na hora. A Launcher descobre o commit atual do repositório e baixa o `apps.json` daquele commit, por isso o cache de 5 minutos do GitHub não atrapalha. Há duas rotas de reserva.
- Cada app mostra ícone, nome, versão instalada, versão disponível, data, tamanho, barra de progresso e um botão de estado: ATUALIZADO, ATUALIZAR, INSTALAR, VERSÃO SUPERIOR INSTALADA, INCOMPATÍVEL ou INDISPONÍVEL.
- **Atualizar todos** faz um por vez e deixa a própria Launcher por último, porque o Android a fecha ao atualizá-la.
- Sem internet: "Não foi possível verificar as atualizações". Ela não diz que está tudo em dia.
- Publicação que o GitHub ainda não terminou de conferir é avisada na tela.

## Segurança
Antes de instalar, confere: endereço do GitHub do dono, tamanho e SHA-256, pacote, assinatura digital (catálogo + app já instalado + assinaturas oficiais gravadas na Launcher), versão maior que a instalada, Android mínimo e processador. Se algo não bate, nada é instalado. Não usa root, Play Store nem Play Services, e não contém senhas do GitHub.

## Android 7.0 e anteriores
O GitHub passou a usar certificados que esses Androids não conhecem. Na 1.7 isso impedia a consulta e os downloads neles. A 1.8 leva as raízes públicas necessárias e continua recusando certificado inválido.

## O que não mudou
Tela inicial, favoritos, ícones, configurações, limpeza, integração ao sistema, nome do pacote e assinatura. O primeiro download do UniTV pelo favorito funciona como antes (inclusive a opção com root); só ganhou a correção de certificados.
