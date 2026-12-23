export const PAGINA = `<!doctype html>
<html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Painel do Órion</title>
<style nonce="NONCE">
:root{--jan:#262629;--lat:#1b1b1d;--lin:#ffffff24;--azul:#0a6cdb;--txt:#f5f5f7;--sua:#b4b4ba;--ouro:#e9c46a}
*{box-sizing:border-box}
html{background:#0d0f16}
body{margin:0;min-height:100vh;background:linear-gradient(#343e58,#0d0f16) fixed;color:var(--txt);font:16px/1.45 -apple-system,BlinkMacSystemFont,Inter,"Segoe UI",Roboto,sans-serif;padding:24px 16px}
main{max-width:820px;margin:0 auto;display:grid;gap:20px}
.jan{background:var(--jan);border:1px solid var(--lin);border-radius:14px;overflow:hidden;box-shadow:0 18px 50px #0006}
.barra{display:flex;align-items:center;gap:8px;padding:12px 16px;border-bottom:1px solid var(--lin);font-weight:600}
.barra i{width:13px;height:13px;border-radius:50%;background:#ff5f57}.barra i+i{background:#febc2e}.barra i+i+i{background:#28c840}
.barra span{margin-left:8px;flex:1}
.corpo{padding:16px}
button{font:inherit;color:var(--txt);background:#ffffff1f;border:0;border-radius:8px;padding:9px 16px;min-height:44px;cursor:pointer}
button.p{background:var(--azul);font-weight:600}button.x{color:#ffb3ae}
button:focus-visible,input:focus-visible,select:focus-visible{outline:2px solid #fff;outline-offset:1px}
label{display:grid;gap:6px;color:var(--sua);font-size:14px}
input,select{font:inherit;color:var(--txt);background:var(--lat);border:1px solid var(--lin);border-radius:8px;padding:9px 12px;min-height:44px;width:100%}
form{display:grid;gap:14px}.linha{display:flex;gap:10px;flex-wrap:wrap}
.item{display:flex;flex-wrap:wrap;gap:10px;align-items:center;padding:14px 0;border-bottom:1px solid var(--lin)}.item:last-child{border:0}
.item>div{flex:1 1 150px;min-width:0}.item b{display:block}.item small{color:var(--sua);font-size:14px;overflow-wrap:anywhere}
.item small.ruim{color:#ffb3ae}.item select{width:auto;min-width:170px}
.barra em{font-style:normal;font-weight:400;color:var(--sua);margin-left:8px}
.luz{display:inline-block;width:10px;height:10px;border-radius:50%;background:#6b6b70;margin-right:8px}.luz.on{background:#28c840}.luz.mal{background:#ff5f57}
.vazio{color:var(--sua);margin:6px 0}
#aviso{position:fixed;left:50%;bottom:24px;transform:translateX(-50%);background:#000d;border:1px solid var(--lin);border-radius:10px;padding:12px 20px;max-width:90vw}
@media(max-width:560px){.item button{padding:9px 12px}.item select{flex:1 1 100%}#aviso{width:88vw}}
[hidden]{display:none!important}
#codigo{font-size:24px;letter-spacing:3px;text-transform:uppercase}
</style></head><body>
<main id="login" hidden><section class="jan"><div class="barra"><i></i><i></i><i></i><span>Painel do Órion</span></div><div class="corpo">
<form id="fLogin"><label>Senha do painel<input type="password" id="senha" autocomplete="current-password" required></label><button class="p">Entrar</button></form></div></section></main>
<main id="tudo" hidden>
<section class="jan"><div class="barra"><i></i><i></i><i></i><span>Aparelhos <em id="conta"></em></span><button id="bLigar">Ligar aparelho</button></div><div class="corpo">
<form id="fLigar" hidden><label>Código que aparece na TV<input id="codigo" maxlength="9" autocomplete="off" required></label>
<label>Nome<input id="apNome" maxlength="40" placeholder="Ex.: TV da sala" required></label><label>Lista<select id="apLista"></select></label>
<div class="linha"><button class="p">Ligar</button><button type="button" data-fecha="fLigar">Cancelar</button></div></form><div id="aps"></div></div></section>
<section class="jan"><div class="barra"><i></i><i></i><i></i><span>Minhas listas</span><button id="bLista">Nova lista</button></div><div class="corpo">
<form id="fLista" hidden><label>Nome<input id="lNome" maxlength="40" placeholder="Ex.: Casa 1" required></label>
<label>Tipo<select id="lTipo"><option value="1">Xtream Codes</option><option value="0">M3U / M3U8</option><option value="2">Portal / MAC</option></select></label>
<label id="cUrl"><span></span><input id="lUrl" autocomplete="off" inputmode="url"></label>
<label id="cArq">Ou envie o arquivo M3U (até 1,5 MB)<input id="lArq" type="file" accept=".m3u,.m3u8,.txt"></label>
<label id="cUsu">Usuário<input id="lUsu" autocomplete="off"></label><label id="cSen">Senha da lista<input id="lSen" type="password" autocomplete="new-password"></label>
<label id="cMac">MAC cadastrado no provedor<input id="lMac" placeholder="00:1A:79:00:00:00" maxlength="17"></label>
<div class="linha"><button class="p">Salvar</button><button type="button" data-fecha="fLista">Cancelar</button></div></form><div id="ls"></div></div></section>
<div><button id="bSair">Sair do painel</button></div></main>
<div id="aviso" role="status" hidden></div>
<script nonce="NONCE">
const $=i=>document.getElementById(i),TIPOS=["M3U","Xtream Codes","Portal / MAC"];let D=null,editando=null,tAviso;
function aviso(t){$("aviso").textContent=t;$("aviso").hidden=false;clearTimeout(tAviso);tAviso=setTimeout(()=>$("aviso").hidden=true,5000)}
async function api(m,c,b){let r;try{r=await fetch(c,{method:m,headers:b?{"content-type":"application/json"}:{},body:b&&JSON.stringify(b)})}catch{throw Error("Sem conexão com o painel.")}
const j=await r.json().catch(()=>({}));if(r.status===401&&c!=="/api/entrar"){$("tudo").hidden=true;$("login").hidden=false}if(!r.ok)throw Error(j.erro||"Não deu certo.");return j}
const faz=f=>async e=>{e?.preventDefault?.();const b=e?.submitter;if(b)b.disabled=true;try{await f(e)}catch(x){aviso(x.message)}finally{if(b)b.disabled=false}};
function el(t,o={},...f){const e=Object.assign(document.createElement(t),o);e.append(...f);return e}
const ligada=a=>a.visto&&D.agora-a.visto<18e4;
function quando(a){const v=a.visto;if(!v)return"Ainda não abriu o app";const m=Math.round((D.agora-v)/6e4);return ligada(a)?"Ligada agora":m<60?"Visto há "+m+" min":m<1440?"Visto há "+Math.round(m/60)+" h":"Visto há "+Math.round(m/1440)+" dia(s)"}
function opcoes(s,v){s.replaceChildren(el("option",{value:"",textContent:"Sem lista"}),...D.listas.map(l=>el("option",{value:l.id,textContent:l.nome})));s.value=v||""}
async function carregar(){D=await api("GET","/api/tudo");$("login").hidden=true;$("tudo").hidden=false;desenhar()}
function desenhar(){const n=D.aparelhos.filter(ligada).length;$("conta").textContent=D.aparelhos.length?n+" de "+D.aparelhos.length+(n===1?" ligada":" ligadas"):"";

$("aps").replaceChildren(...(D.aparelhos.length?D.aparelhos.map(a=>{const s=el("select");s.setAttribute("aria-label","Lista de "+a.nome);opcoes(s,a.lista);
s.onchange=faz(async()=>{await api("PUT","/api/aparelho/"+a.id,{nome:a.nome,lista:s.value});aviso("Lista enviada. A TV recebe em até 1 minuto, se estiver ligada, ou ao abrir o app.");await carregar()});
const ruim=a.estado&&a.estado!=="ok";
return el("div",{className:"item"},el("div",{},el("b",{},el("span",{className:"luz"+(ligada(a)?a.canal&&!a.sinal||ruim?" mal":" on":"")}),a.nome),...(ligada(a)&&a.canal?[el("small",{className:a.sinal?"":"ruim",textContent:a.sinal?"Assistindo: "+a.canal:"Sem sinal: "+a.canal}),el("br")]:[]),el("small",{textContent:[quando(a),a.modelo,a.app&&"versão "+a.app].filter(Boolean).join(" · ")}),
...(a.lista?[el("br"),el("small",{className:ruim?"ruim":"",textContent:ruim?"Erro na lista: "+a.estado:a.estado?"Lista recebida":"Aguardando a TV receber"})]:[])),s,
el("button",{textContent:"Renomear",onclick:faz(async()=>{const n=prompt("Novo nome",a.nome);if(n){await api("PUT","/api/aparelho/"+a.id,{nome:n,lista:a.lista});await carregar()}})}),
el("button",{className:"x",textContent:"Remover",onclick:faz(async()=>{if(confirm("Remover "+a.nome+" do painel? Os canais que já estão na TV continuam lá.")){await api("DELETE","/api/aparelho/"+a.id);await carregar()}})}))}):[el("p",{className:"vazio",textContent:"Nenhum aparelho ainda. Na TV, abra Minhas listas › Receber do painel."})]));
$("ls").replaceChildren(...(D.listas.length?D.listas.map(l=>el("div",{className:"item"},el("div",{},el("b",{textContent:l.nome}),el("small",{textContent:TIPOS[l.tipo]+(l.temArquivo?" · arquivo enviado":l.url?" · "+l.url:"")})),
...(D.aparelhos.length>1?[el("button",{textContent:"Usar em todas",onclick:faz(async()=>{if(confirm("Colocar a lista "+l.nome+" em todas as "+D.aparelhos.length+" TVs?")){await api("POST","/api/lista/"+l.id+"/todas");aviso("Lista enviada para todas as TVs.");await carregar()}})})]:[]),el("button",{textContent:"Editar",onclick:()=>formLista(l)}),el("button",{className:"x",textContent:"Apagar",onclick:faz(async()=>{if(confirm("Apagar a lista "+l.nome+"?")){await api("DELETE","/api/lista/"+l.id);await carregar()}})}))):[el("p",{className:"vazio",textContent:"Nenhuma lista ainda."})]))}
function campos(){const t=+$("lTipo").value,ed=editando&&editando.tipo===t;$("cArq").hidden=t!==0;$("cUsu").hidden=$("cSen").hidden=t!==1;$("cMac").hidden=t!==2;
$("cUrl").firstElementChild.textContent=["Link da lista","Servidor","Endereço do portal"][t];$("lUrl").placeholder=ed&&t===0?"Em branco mantém a lista atual":["http://exemplo.com/lista.m3u","http://exemplo.com:8080","http://exemplo.com/c/"][t];
$("lSen").placeholder=ed?"Em branco mantém a atual":""}
function formLista(l){editando=l||null;$("fLista").reset();if(l){$("lNome").value=l.nome;$("lTipo").value=l.tipo;$("lUrl").value=l.url||"";$("lUsu").value=l.usuario||"";$("lMac").value=l.mac||""}$("fLista").hidden=false;campos();$("lNome").focus()}
$("lTipo").onchange=campos;$("bLista").onclick=()=>formLista();
$("bLigar").onclick=()=>{$("fLigar").reset();opcoes($("apLista"),D.listas.length===1?D.listas[0].id:"");$("fLigar").hidden=false;$("codigo").focus()};
document.querySelectorAll("[data-fecha]").forEach(b=>b.onclick=()=>$(b.dataset.fecha).hidden=true);
$("fLogin").onsubmit=faz(async()=>{await api("POST","/api/entrar",{senha:$("senha").value});$("senha").value="";await carregar()});
$("fLigar").onsubmit=faz(async()=>{await api("POST","/api/ligar",{codigo:$("codigo").value,nome:$("apNome").value,lista:$("apLista").value});$("fLigar").hidden=true;aviso("Aparelho ligado.");await carregar()});
$("fLista").onsubmit=faz(async()=>{const a=$("lArq").files[0],t=+$("lTipo").value;await api(editando?"PUT":"POST","/api/lista"+(editando?"/"+editando.id:""),{nome:$("lNome").value,tipo:t,url:$("lUrl").value,usuario:$("lUsu").value,senha:$("lSen").value,mac:$("lMac").value,arquivo:t===0&&a?await a.text():""});$("fLista").hidden=true;aviso("Lista salva. As TVs ligadas recebem em até 1 minuto.");await carregar()});
$("bSair").onclick=faz(async()=>{await api("POST","/api/sair");location.reload()});
setInterval(()=>{if(!$("tudo").hidden&&!document.hidden&&!document.activeElement?.matches("select"))carregar().catch(()=>{})},15000);
carregar().catch(()=>{$("login").hidden=false;$("senha").focus()});
</script></body></html>`;
