# Órion

Player leve de listas para Google TV, Fire TV (Fire OS) e tablet Android. Não acompanha nenhum canal: você cadastra a sua própria lista.

- **Fontes:** M3U/M3U8, Xtream Codes e Portal Stalker/MAC
- **Vídeo:** H.264 e H.265 pelo decodificador do aparelho, até 4K
- **Android:** 6.0 ou mais novo. Não funciona em Fire TV com Vega OS

## Modo simplificado (padrão)

Abre no último canal assistido, nunca em um canal adulto.

| Tecla | Ação |
|---|---|
| Cima / baixo | Troca de canal |
| OK | Mostra ou esconde a lista |
| Direita duas vezes, depois OK | Abre o menu dos 3 pontinhos |
| Botão ☰ duas vezes | Abre o menu direto |
| Segurar OK por 3 segundos | Também abre o menu |

## Modo completo

| Tecla | Ação |
|---|---|
| Cima / baixo | Troca de canal |
| OK ou esquerda | Abre a lista |
| Segurar OK | Favoritar, áudio, legenda e formato |
| Segurar OK em um canal da lista | Favoritar ou marcar como adulto |

O rodapé mostra resolução, codec e velocidade ao entrar em um canal. O tempo é escolhido em **Ajustes > Informações do canal**.

## Painel

Painel privado no Cloudflare para enviar listas às TVs. A TV aparece sozinha no painel quando o app é aberto e só recebe algo depois que o dono clica em **Aceitar**.
Para publicar uma versão nova do painel, abra `painel/atualizar.command`; para trocar de conta ou de senha, `painel/instalar.command`. As senhas ficam só no Cloudflare.

## Atualização automática

No Android 12 ou mais novo, o app instala a versão nova sozinho quando a pessoa sai dele. A primeira atualização é confirmada pelo menu; antes do Android 12, todas são.

## Lançar uma versão nova

1. Aumente `versionCode` e `versionName` em `app/build.gradle.kts`
2. Rode `./publicar.sh "O que mudou"`
3. Envie para o GitHub

Os aparelhos procuram a versão nova em `dist/versao.json` ao abrir o app.

**Guarde a pasta `chave/`.** Ela não vai para o GitHub. Sem ela, não dá para atualizar os apps já instalados.
