# 3dantas Monitor

Quanto falta pra tirar a peça da mesa? Acompanhe suas impressoras Bambu Lab no Android e no Wear OS. O painel mostra o estado da impressão, a porcentagem e a previsão de término quando a impressora informa esses dados.

[Ver a demonstração](https://gabriel-dantas98.github.io/3dantas-monitor/) · [Baixar a versão 0.4.0](https://github.com/gabriel-dantas98/3dantas-monitor/releases/tag/v0.4.0)

<p align="center">
  <img src="docs/assets/phone-dashboard.png" width="170" align="middle" alt="Painel Android com leituras simuladas das impressoras">
  <img src="docs/assets/watch-printing.png" width="138" align="middle" alt="Impressão simulada em andamento no Wear OS">
  <br>
  <em>Celular e relógio com dados simulados.</em>
</p>

Projeto independente, sem vínculo com a Bambu Lab. O app só consulta as impressoras. Para ver leituras reais, você precisa de internet e de uma conta global da Bambu Cloud com as impressoras vinculadas. No relógio, toque em **Ver demonstração** para experimentar sem conta.

## Instalação

O celular precisa de Android 11 ou superior. No Wear OS, a versão mínima é a API 30. Você pode usar só o celular, só o relógio ou os dois. Para conectar os apps, use aparelhos já pareados com Google Play Services.

1. Abra a [release v0.4.0](https://github.com/gabriel-dantas98/3dantas-monitor/releases/tag/v0.4.0). Baixe `3dantas-Android.apk` para o celular e `3dantas-WearOS.apk` para o relógio. O arquivo `3dantas.owl` é opcional e serve para o Oma Launcher.
2. Confira o SHA-256 dos arquivos baixados com os valores de `SHA256SUMS`. Se baixou os quatro arquivos na mesma pasta, rode `shasum -a 256 -c SHA256SUMS` nela. Se algum resultado divergir, interrompa a instalação.
3. Abra o APK do celular no Android. Para o relógio, instale o ADB (Android SDK Platform Tools) no computador e ative a depuração sem fio no Wear OS. Na mesma rede Wi-Fi, use os endereços de pareamento e conexão do relógio. As portas podem ser diferentes.

```sh
adb pair IP:PORTA_DE_PAREAMENTO
adb connect IP:PORTA_DE_CONEXAO
adb devices
adb -s IP:PORTA_DE_CONEXAO install -r 3dantas-WearOS.apk
```

Substitua os endereços pelos do seu relógio e confira o destino em `adb devices`. Desative a depuração ao terminar.

**Se você usava um protótipo 0.3.x**, mantenha as instalações de teste. A versão pública tem outro pacote e outra assinatura. Para continuar usando os dois aparelhos juntos, instale os dois APKs públicos como apps novos e entre uma vez pelo celular. A sessão antiga não migra.

## Primeira leitura

1. No celular, informe o e-mail da conta Bambu e confirme os seis dígitos recebidos. Toque em **Usar neste celular** para salvar a sessão e abrir o painel.
2. No relógio, escolha **Entrar com Bambu → Entrar pelo celular**. Se preferir fazer tudo no pulso, escolha **Usar o relógio**.
3. No painel do celular, toque em **Conectar relógio**. Mantenha os dois apps abertos, com Bluetooth ligado. Só toque em **Enviar ao meu relógio** se você iniciou o pedido. Aguarde a confirmação de que o relógio salvou a sessão.

O pedido expira em dois minutos. Se precisar repetir, deixe só um relógio conectado por perto e reinicie a busca nos dois apps.

### Na tela inicial e no pulso

- No **Android**, toque em **Adicionar widget** ou procure o 3dantas na lista de widgets da tela inicial.
- No **Oma Launcher**, toque em **Adicionar atalho**, confirme a fixação e importe `3dantas.owl` no Oma. Com o código deste repositório, também dá para abrir a importação com `python3 oma/import.py` e um único celular autorizado no ADB por USB. O cartão lê os atalhos de até duas impressoras. Mantenha o atalho fixado.
- No **Wear OS**, adicione o bloco do 3dantas ao lado do mostrador. Em **Opções**, ajuste a vibração para pausa, falha ou conclusão de uma impressão já detectada.

Confira a hora da última leitura. Cada aparelho inicia no máximo uma atualização por minuto e o sistema pode atrasar atualizações em segundo plano. Se faltarem dados, abra o painel e toque em **Atualizar**.

## Como os dados chegam

```mermaid
flowchart TD
  cloud["Bambu Cloud global"] -->|"HTTPS e MQTT com TLS"| phone["Android · phone"]
  cloud -->|"HTTPS e MQTT com TLS"| watch["Wear OS · app"]
  phone -.->|"Sessão autorizada via Wear Data Layer"| watch
  phone --> widget["Widget Android"]
  phone -->|"Atalhos dinâmicos"| oma["Cartão Oma"]
  watch --> tile["Bloco e alertas"]
```

Depois de entrar, cada aparelho consulta a nuvem por conta própria. O projeto não opera um servidor intermediário. A integração depende de interfaces da Bambu Cloud que podem mudar. Veja os [limites do cliente](tests/cloud/README.md).

**A sessão da Bambu pode ter permissões além da leitura.** Cada aparelho salva o token cifrado com uma chave do Android Keystore. Para remover o acesso local dos dois, use **Sair deste celular** e **Sair da conta** no relógio. Nunca publique códigos, tokens, números de série ou capturas com dados da conta.

## O que já foi testado

Nos protótipos 0.3.x, confirmamos a sincronização entre um Xiaomi 12 com Android 15 e um Galaxy Watch4 (SM-R870), com impressoras A2L e A1 mini. O cartão foi testado no Oma Launcher 1.22.0. O Galaxy S20 FE serviu para transferir o APK ao relógio. O widget Android padrão foi testado apenas com Robolectric.

## Desenvolvimento

Para reproduzir o ambiente da CI, use JDK 21, Android SDK 35 com Build Tools 35.0.0, Bash, Python 3, `curl` e `shasum`. Defina `ANDROID_HOME` com o diretório do SDK e rode na raiz do repositório.

```sh
./scripts/check.sh
./gradlew :phone:assembleDebug :app:assembleDebug
```

Para atualizar as capturas da página e as prévias do bloco a partir dos testes, rode `./scripts/previews.sh` após a suíte. Revise as imagens geradas antes de versioná-las e execute a suíte novamente para incluir os recursos no build.

O primeiro comando verifica o projeto e o site, roda testes de JVM pelos scripts de shell, testes de debug e lint, e compila os APKs de release sem assinatura. O segundo gera os APKs de desenvolvimento em `phone/build/outputs/apk/debug/` e `app/build/outputs/apk/debug/`.

| Canal | Pacote nos dois aparelhos |
| --- | --- |
| Release pública | `br.com.gdantas.monitor` |
| Debug atual | `br.com.gdantas.monitor.debug` |
| Protótipos 0.3.x | `br.com.gdantas.watch` |

Use o mesmo canal e certificado nos dois aparelhos para testar a transferência. O cartão Oma distribuído procura o pacote público. A lógica de sessão e leitura fica em `shared/`. Consulte o [guia de contribuição](AGENTS.md) e o [roteiro de release](.agents/playbooks/release.md) antes de distribuir uma versão.
