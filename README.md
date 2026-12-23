# Órion

Player leve de listas para Google TV, Fire TV (Fire OS) e tablet Android. Não acompanha nenhum canal: você cadastra a sua própria lista.

- **Fontes:** M3U/M3U8, Xtream Codes e Portal Stalker/MAC
- **Vídeo:** H.264 e H.265 pelo decodificador do aparelho, até 4K
- **Android:** 6.0 ou mais novo. Não funciona em Fire TV com Vega OS

## Modo simplificado (padrão)

Abre no último canal assistido, nunca em um canal adulto. Só cima e baixo funcionam.
Para abrir o menu, segure **OK por 5 segundos** (no tablet, segure os 3 pontinhos).

## Modo completo

| Tecla | Ação |
|---|---|
| Cima / baixo | Troca de canal |
| OK ou esquerda | Abre a lista |
| Segurar OK | Favoritar, áudio, legenda e formato |
| Segurar OK em um canal da lista | Favoritar ou marcar como adulto |

O rodapé mostra resolução, codec e velocidade ao entrar em um canal. O tempo é escolhido em **Ajustes > Informações do canal**.

## Painel

Painel privado no Cloudflare para enviar listas às TVs. Na TV: **Minhas listas > Receber do painel**; no painel: **Ligar aparelho**.
Para publicar ou trocar a senha, abra `painel/instalar.command` no Mac. As senhas ficam só no Cloudflare.

## Atualização automática

No Android 12 ou mais novo, o app instala a versão nova sozinho quando a pessoa sai dele. A primeira atualização é confirmada pelo menu; antes do Android 12, todas são.

## Lançar uma versão nova

1. Aumente `versionCode` e `versionName` em `app/build.gradle.kts`
2. Rode `./publicar.sh "O que mudou"`
3. Envie para o GitHub

Os aparelhos procuram a versão nova em `dist/versao.json` ao abrir o app.

**Guarde a pasta `chave/`.** Ela não vai para o GitHub. Sem ela, não dá para atualizar os apps já instalados.
