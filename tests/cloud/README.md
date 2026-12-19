# Testar o cliente HTTPS sem conta

Na raiz do projeto, use o JDK 17 ou 21 e a [implementação Android de org.json para JVM](https://repo.maven.apache.org/maven2/com/vaadin/external/google/android-json/0.0.20131108.vaadin1/android-json-0.0.20131108.vaadin1.jar). O teste recebe o JAR local. A versão usada tem SHA-256 `dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79`.

```sh
sh tests/cloud/test.sh /caminho/para/android-json.jar
```

O teste roda em uma JVM separada e substitui as conexões HTTPS por respostas em memória. Verifica código por e-mail, desafio adicional, vínculo de dispositivos, usuário MQTT, bloqueio de redirecionamento, limites de tamanho, falhas de rede e mensagens sem dados da conta. A saída esperada é `CloudClient OK | HTTPS simulado | 0 conexões externas`.

## Limites do cliente

O [CloudClient](../../shared/src/main/java/br/com/gdantas/watch/CloudClient.java) usa a região global. Os dois POST pedem e validam o código digitado pelo dono. O [fluxo de código e a consulta de vínculos](https://github.com/mqtt-home/mqtt-bambu/blob/345f5a772710a5149c91b62c68d1b9611f6576c9/app/bambu/cloud.go#L199-L303) vêm de observações da comunidade. O [GET de vínculos](https://github.com/Doridian/OpenBambuAPI/blob/main/cloud-http.md#get-v1iot-serviceapiuserbind) lista dispositivos já associados. O código de acesso local da impressora é descartado. Se a sessão não informar o usuário MQTT, o cliente consulta apenas o identificador necessário no perfil.

O [endpoint de estado atual por HTTPS](https://github.com/Doridian/OpenBambuAPI/blob/main/cloud-http.md#get-v1iot-serviceapiuserprint) mostra exemplos com `progress` e `prediction` nulos. Não há base ali para interpretar `prediction` como minutos restantes. Para impressoras ativas, o cliente aceita apenas porcentagens válidas em `mc_percent`, `print_percent` ou `progress` e minutos explícitos em `mc_remaining_time`. O teste cobre zero, valores inválidos, impressoras fora da lista, offline e tarefas encerradas. Em primeiro plano, se a leitura inicial estiver incompleta, o app pode substituir a consulta comum por [uma leitura com force=true](https://github.com/ClusterM/open-bamboo-networking/blob/master/STATUS.md), no máximo uma vez a cada cinco minutos por sessão em memória. O MQTT complementa essa leitura. A integração não consulta o histórico de tarefas.

A [Bambu permite monitoramento dentro de limites razoáveis](https://forum.bambulab.com/t/a-postmortem-on-this-weeks-cloud-traffic-anomaly/262567) e pede identificação própria. Usamos `3dantasWatch`. A credencial de conta pode permitir outras operações. Não há garantia de aceitação desse identificador, escopo exclusivo de leitura ou funcionamento em conta real. Se houver recusa ou desafio de segurança, interromper o fluxo. A simulação não envia e-mails, testa a autenticação real ou mede a latência da nuvem.
