# Luiz Launcher 1.6

- Mantém as funções da 1.5, favoritos e permissões originais.
- Configurações > Integração ao sistema: diferencia instalação comum e aplicativo do sistema; oferece verificação explícita.
- Sem root: instalação comum, sem bloqueio. Com root: perfil de integração pré-selecionado para o dispositivo RK322x, Android API 25, fingerprint exato rv.1.0.20251114.
- Checagens somente de leitura antes da confirmação: root, fingerprint, layout ext4 em somente leitura, propriedades de verificação, ferramentas e espaço disponível.
- Após confirmação, copia o APK para /system/app/LuizLauncher, compara bytes, ajusta permissões, tenta aplicar contexto de arquivo, restaura somente leitura; não toca no bootloader, não desativa verificação e não remove a launcher original.
- Não reinicia nem restaura de fábrica automaticamente. O estado após reboot deve ser verificado. O fabricante pode impor uma tela inicial padrão. Preferências pessoais e atualizações comuns serão apagadas numa restauração.
- A cópia de sistema não é sobrescrita automaticamente. Em caso de falha ou atualização dessa cópia, use recuperação/ADB com backup e verificação do modelo.
- Outros firmwares permanecem em modo normal até auditoria própria. Root sozinho não garante compatibilidade.
