# Regras do projeto

## Leituras

O monitor consulta a Bambu Cloud global. Preserve o uso de HTTPS e MQTT com TLS, sem publicar comandos para a impressora. Respeite os limites de consulta de `Poller` e `PrinterFeed`. Interrompa as tentativas automáticas diante de 401, 403, 429 ou verificação adicional.

Em `Reports` e `Reading`, diferencie ausência de dados, zero e leitura antiga. Ao trocar de tarefa, descarte o progresso anterior. Mantenha a associação pela impressora mesmo quando a lista mudar de ordem. Perder a conexão não confirma o fim de uma impressão.

## Conta e privacidade

- Proteja a sessão local com o Android Keystore e mantenha o backup desativado. Preserve a escolha separada de salvar no celular e enviar ao relógio.
- Em `PhoneLink`, exija um único aparelho próximo, pedido válido e confirmação explícita no celular. O relógio só confirma o recebimento depois de salvar a sessão. Descarte pedidos expirados e mensagens de outro aparelho.
- Ao sair, remova a sessão e os dados da conta das superfícies locais. Não registre e-mail, código, token, número de série, histórico de tarefas ou respostas reais em logs e testes.
- O cartão Oma lê atalhos após a escolha de fixar o painel. Limite o conteúdo compartilhado ao modelo, ao ícone e ao estado ou percentual. Mantenha a demonstração pública sem autenticação e sem acesso à conta.

## Interface e distribuição

Mantenha os textos de Android e Wear OS nos recursos em português e inglês. Confira telas redondas, tamanhos de fonte e descrições de acessibilidade. O estado deve ser legível mesmo sem cor.

Preserve o mesmo `applicationId` e certificado nos dois APKs de cada canal. O ID público é `br.com.gdantas.monitor` e o de debug é `br.com.gdantas.monitor.debug`. Os protótipos 0.3.x usam `br.com.gdantas.watch`. Confira o ID usado pelo cartão Oma ao alterar o empacotamento. Nunca inclua chaves privadas, senhas, arquivos locais de configuração ou APKs no histórico do repositório.
