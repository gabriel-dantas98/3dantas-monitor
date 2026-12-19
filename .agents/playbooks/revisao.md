# Revisão de mudanças

1. Confira o diff e identifique quais telas ou dados atravessam mais de um módulo. Em correções, reproduza a falha e acrescente um teste que a detecte.
2. Rode `./scripts/check.sh` na raiz. Confira os resultados de cada suíte e o lint dos dois módulos. Registre testes ignorados, falhas e verificações que não conseguiu executar.
3. Exercite os cenários afetados abaixo. Use simulações para provocar erros de rede e respostas da nuvem. Nunca use uma impressora real para provocar uma falha.
4. Revise as evidências do PR conforme [AGENTS.md](../../AGENTS.md). Registre também o risco da mudança e como desfazê-la.

| Cenário | Resultado esperado |
| --- | --- |
| Primeiro acesso | A demonstração no relógio funciona sem conta. Cancelar a entrada no celular não salva a sessão. |
| Transferência | Só o pedido atual recebe a sessão após o toque de confirmação. Expiração, dois aparelhos próximos e falha ao salvar não indicam sucesso. |
| Leitura incompleta ou antiga | Falta de porcentagem ou previsão fica visível. Uma leitura antiga não dispara vibração. |
| Duas impressoras | Trocar a ordem da lista ou iniciar outra tarefa preserva o estado de cada impressora. |
| Tela inicial | Confira a paginação do widget com mais de duas impressoras. No Oma, confira os atalhos com o painel fixado e depois de sair da conta. |
| Relógio | Confira o bloco e as opções em tela redonda. Pausa, falha e conclusão de uma impressão detectada disparam os avisos esperados, sem repetição. |
| Saída local | O painel do aparelho perde acesso aos dados da conta. A sessão no outro aparelho permanece independente. |

Para renovar as capturas do site, rode `./scripts/previews.sh` depois dos testes Robolectric. Confira o diff de `docs/assets/` e identifique as capturas como simuladas.

Para o teste de navegação, selecione apenas um relógio ou emulador Wear OS de teste sem sessão e rode `./gradlew :app:connectedDebugAndroidTest`. Confira se `WatchSmokeTest` foi executado. Ele abre a entrada e volta à tela inicial, sem validar login ou sincronização. Não limpe dados de um aparelho em uso para rodar esse teste.
