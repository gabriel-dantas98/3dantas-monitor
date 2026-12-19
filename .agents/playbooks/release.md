# Release pública

## Preparar e assinar

1. Confira o commit, a tag prevista e os dois módulos. Mantenha `versionName` e `versionCode` iguais nos dois módulos e aumente o código a cada versão. Atualize o README, o site e as notas da versão, incluindo limitações dos testes.
2. Siga o [roteiro de revisão](revisao.md) e rode `./scripts/check.sh` no commit que será distribuído. Resolva falhas antes de assinar.
3. Em ambiente de confiança, exporte `KEYSTORE` com o caminho do arquivo PKCS12, `KEY_ALIAS` com o nome da chave e `STORE_PASS_FILE` com o caminho do arquivo de senha. A chave e o arquivo PKCS12 devem usar a mesma senha. Mantenha os arquivos fora do repositório. Rode `./scripts/sign.sh`. Não exiba senhas nem habilite rastreamento do shell. Preserve a chave das versões públicas anteriores.
4. Na pasta `dist/`, confira as assinaturas com as ferramentas do Android SDK.

```sh
tools="$ANDROID_HOME/build-tools/35.0.0"
for apk in 3dantas-Android.apk 3dantas-WearOS.apk; do
  "$tools/apksigner" verify --verbose --print-certs "$apk" || exit 1
  "$tools/aapt" dump badging "$apk" | grep '^package:' || exit 1
done
shasum -a 256 -c SHA256SUMS
```

Os dois APKs devem ter o mesmo certificado de distribuição, o pacote `br.com.gdantas.monitor` e as versões previstas. Compare a impressão digital SHA-256 do certificado com o registro de distribuição. Confira se `3dantas.owl` usa o mesmo pacote e se as somas cobrem os três arquivos finais.

## Publicar e conferir

- Nos aparelhos de teste disponíveis, confira instalação, abertura e conexão usando os dois APKs assinados. Preserve instalações de debug. Registre a versão realmente testada e qualquer etapa pendente.
- Na release do commit revisado, anexe apenas `3dantas-Android.apk`, `3dantas-WearOS.apk`, `3dantas.owl` e `SHA256SUMS`. Descreva as mudanças, as instruções de atualização e os testes físicos e simulados em separado.
- Depois da publicação, abra o site e os links da release sem autenticação. Baixe os anexos em uma pasta vazia e repita as verificações de assinatura e integridade.
- Se um arquivo falhar na conferência, interrompa a distribuição e sinalize a versão afetada. Publique a correção em uma nova versão, com código maior e a mesma chave. Não substitua binários silenciosamente.
