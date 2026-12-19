# Guia para trabalhar no 3dantas Monitor

Leia [DESIGN.md](DESIGN.md) e as [regras do projeto](.agents/rules/projeto.md) antes de editar. Este repositório é público. Use dados fictícios em testes, exemplos e capturas.

- `phone/` contém o painel Android, o widget e os atalhos usados pelo cartão de `oma/`.
- `app/` contém o app Wear OS, o bloco (Tile) e os alertas por vibração.
- `shared/` é compilado nos dois APKs. Uma mudança aqui exige testar os dois.
- `tests/` cobre a integração com a nuvem e a interpretação das leituras em JVM.

Siga o [roteiro de revisão](.agents/playbooks/revisao.md). Ao criar ou atualizar um PR, inclua uma seção **Evidências** na descrição do próprio PR e mantenha-a em dia com o último commit.

- Para mudanças visuais, publique capturas e gravações ou GIFs das telas e interações afetadas. Mostre celular e relógio quando o fluxo atravessar os dois. Para o site, cubra desktop e celular.
- Para mudanças sem interface, inclua os comandos e a saída relevante dos testes ou de uma execução.
- Legende cada evidência. Distinga aparelho físico, emulador, Robolectric e dados simulados. Informe o que ficou sem teste. Confira se a mídia abre para quem revisa e se nenhum quadro, log ou metadado expõe dados pessoais, identificadores ou segredos.

Para distribuir uma versão, siga o [roteiro de release](.agents/playbooks/release.md). Preserve as instalações de teste e as sessões existentes.
