# VSS Guard & Optimizer

Antivírus, anti-adware, limpeza e otimização para Android, com design minimalista.

**Baixar:** [VSS-Guard.apk (última versão)](https://github.com/jon-devm/vss-guard/releases/latest/download/VSS-Guard.apk) · Android 8 ou mais novo.

## O que faz

**Proteção (antivírus e anti-adware)**
- Analisa todos os apps instalados pelo usuário: trojans bancários (acessibilidade + sobreposição/SMS), apps que se passam por bancos e apps famosos, administradores do aparelho, apps escondidos que iniciam sozinhos, leitura de SMS e notificações, apps que instalam outros apps, chave de teste.
- Análise profunda: abre o código (DEX) de cada app procurando kits de adware conhecidos e compara o hash do APK com a base de ameaças.
- Analisa instaladores `.apk` guardados no aparelho antes de você abrir.
- Proteção automática: confere cada app novo ou atualizado e avisa por notificação.
- Base de ameaças atualizável em [`signatures/db.json`](signatures/db.json) — o app baixa a versão nova sozinho.

**Ferramentas**
- Checagem do sistema: bloqueio de tela, depuração USB, atualização de segurança, root, criptografia e apps que podem instalar outros apps.
- Verificador de links contra golpes: imitação de bancos, lojas e gov.br, letras disfarçadas, encurtadores (mostra o destino real), domínios de risco. Aceita link compartilhado de qualquer app.
- Privacidade: quem tem acesso a câmera, microfone, localização (inclusive em segundo plano), SMS, chamadas e contatos.
- Analisar um .apk antes de instalar: no gerenciador de arquivos, abra o instalador com "Analisar com VSS Guard".
- Botão "VSS Boost" nas Configurações Rápidas para liberar memória sem abrir o app.

**Limpeza**
- Temporários, miniaturas, restos de apps desinstalados, instaladores já usados, pastas vazias, lixeira da galeria, arquivos grandes.
- Profunda: arquivos repetidos (comparação por conteúdo) e downloads antigos.
- Limpeza automática semanal (só o que é seguro).
- Cache dos outros apps (com atalho para limpar, já que o Android não permite apagar direto).

**Otimizar**
- Liberar memória fechando apps parados, com a medição real do que foi liberado.
- "Quem mostrou esse anúncio?": lista os apps que abriram uma tela nos últimos 20 minutos.
- Escudo de notificações: lista os apps (suspeitos primeiro) com atalho para desligar as notificações de propaganda.
- Bloqueio de anúncios na rede com DNS privado.
- Apps que podem aparecer por cima de outros e apps sem uso há 30 dias.

## Por que não pede acesso a SMS, notificações ou acessibilidade

O Play Protect aprimorado (ativo no Brasil) bloqueia apps baixados fora da loja que pedem essas permissões. O VSS Guard não usa nenhuma delas.

## Atualizar a base de ameaças

Todo dia o workflow **Atualizar base de ameaças** baixa listas públicas de phishing (Phishing.Database, OpenPhish, URLhaus), separa os domínios que imitam marcas brasileiras ou estão hospedados em `.br` e publica uma nova versão de `signatures/db.json`. Os celulares baixam sozinhos. Para rodar na hora: aba Actions → Atualizar base de ameaças → Run workflow.

Edição manual também funciona:

Edite `signatures/db.json`, aumente `version` e faça commit. Campos:
- `packages`: nome do pacote → nome da ameaça
- `sha256`: hash SHA-256 do APK → nome
- `certs`: SHA-256 do certificado de assinatura → nome
- `domains`: domínio de golpe → nome (usado pelo verificador de links)
- `markers`: trecho de código (descritor de classe no DEX, ex. `Lcom/exemplo/`) com `severity` 2 (adware) ou 3 (malware)

## Compilar

O GitHub Actions gera o APK a cada push na `main` e publica em Releases. Localmente: `./gradlew assembleRelease` (JDK 17 + Android SDK 35).

Desenvolvido por VSS CAP SYSTEMS.
