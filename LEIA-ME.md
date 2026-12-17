# Luiz Launcher 1.3

Launcher nativo para Android 5.0+ (API 21), sem bibliotecas externas, sem permissão de internet, sem publicidade e sem serviços em segundo plano.

- Home horizontal com favoritos persistentes.
- Adicione pelo cartão +; pressione e segure OK (ou MENU) para editar, mover ou remover favoritos.
- Todos os apps: somente atividades que podem ser abertas; sem ocultar ou desinstalar apps do sistema.
- Configurações: atalhos de Wi-Fi, Android e tela inicial padrão.
- UniTV e YouTube são sugeridos inicialmente quando presentes, e podem ser removidos dos favoritos.
- O APK de teste é assinado com a chave debug local do Lenovo. Preserve essa chave para atualizações da mesma instalação.

## Compilação
No Lenovo, execute compilar.ps1 com o SDK Android 35/build-tools 35.0.0 e o JDK 17 local utilizado na compilação. 
O APK é produzido na área de trabalho. Não requer root.

## Limpeza real (1.1)
O cartão fixo Limpar cache verifica root na hora. Sem root, exibe aviso e não remove nada. Com root, permite selecionar UniTV e YouTube; mede somente as pastas de cache internas e externas, exclui seus conteúdos e mede novamente. O histórico armazena resultados confirmados. Não remove EPG, arquivos de Downloads, contas, bancos de dados ou configurações. Não há limpeza automática em segundo plano nesta versão.

## Proteção (1.2)
Apenas no firmware Allwinner dolphin-fvd-p1 validado, com Luiz Launcher definido como Home, oferece bloqueio dos 12 pacotes auditados e restauração por componente instalado. Ativação automática opt-in, uma vez por inicialização (boot_count; se indisponível, uma vez por processo). Sem serviço em segundo plano ou internet. Não apaga arquivos nem reinstala pacotes ausentes. O relatório verifica os estados no gerenciador de pacotes. Restaurar desativa o modo automático.

## Limpeza (1.3)
Mesmo cartão fixo com escolha de somente cache ou cache e dados. Seleção individual ou de todos os apps elegíveis; exclui launchers, apps essenciais/sistema, ferramentas de root e componentes protegidos (YouTube TV explicitamente permitido). Limpeza de dados usa pm clear --user 0 com confirmação irreversível e mede dados internos e externos antes/depois. Não desinstala APK. Nenhuma limpeza automática.
