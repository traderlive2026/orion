export const PAGINA = `<!doctype html>
<html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Painel do Órion</title>
<style nonce="NONCE">
:root{--jan:#262629;--lat:#1b1b1d;--lin:#ffffff24;--azul:#0a6cdb;--txt:#f5f5f7;--sua:#b4b4ba;--ouro:#e9c46a;--ruim:#ffb3ae}
*{box-sizing:border-box}
html{background:#0d0f16}
body{margin:0;min-height:100vh;background:linear-gradient(#2c364d,#0d0f16) fixed;color:var(--txt);font:16px/1.45 -apple-system,BlinkMacSystemFont,Inter,"Segoe UI",Roboto,sans-serif;padding:28px 16px 48px}
main{max-width:min(1480px,96vw);margin:0 auto;display:grid;gap:36px}
h1,h2{margin:0;font-weight:650;line-height:1.2}h1{font-size:28px}h2{font-size:20px}
.cab{display:flex;flex-wrap:wrap;align-items:center;gap:10px;margin-bottom:14px}.cab>div{flex:1 1 200px}.cab p{margin:4px 0 0;color:var(--sua)}
button{font:inherit;color:var(--txt);background:#ffffff1f;border:0;border-radius:10px;padding:9px 16px;min-height:44px;cursor:pointer}
button:hover{background:#ffffff2e}button.p{background:var(--azul);font-weight:600}button.p:hover{background:#1c7bea}button.x{color:var(--ruim)}
button:focus-visible,input:focus-visible,select:focus-visible,summary:focus-visible{outline:2px solid #fff;outline-offset:2px}
label{display:grid;gap:6px;color:var(--sua);font-size:14px}
input,select{font:inherit;color:var(--txt);background:var(--lat);border:1px solid var(--lin);border-radius:10px;padding:9px 12px;min-height:44px;width:100%}
form{display:grid;gap:16px}.linha{display:flex;gap:10px;flex-wrap:wrap}
.cx{background:var(--jan);border:1px solid var(--lin);border-radius:16px}
#aps,#ls,#novas{display:grid;gap:12px}
.tv{padding:18px 20px;display:grid;grid-template-columns:minmax(0,1fr) minmax(280px,42%);gap:16px 24px;align-items:center}
.tv .nome{display:flex;align-items:center;gap:10px;font-size:17px;font-weight:600}.tv .canal{font-size:24px;font-weight:650;line-height:1.25;margin:6px 0 2px;overflow-wrap:anywhere}
.tv small,.sub{color:var(--sua);font-size:14px;display:block;overflow-wrap:anywhere}small.ruim,.tv .ruim{color:var(--ruim)}
.tv .acao{display:grid;gap:10px}.tv.off{padding:14px 20px}.tv.off .acao{grid-template-columns:1fr auto}.tv.off .nome{color:#d4d4d9}
.luz{flex:none;width:11px;height:11px;border-radius:50%;background:#6b6b70}.luz.on{background:#28c840}.luz.mal{background:#ff5f57}
.grupo{color:var(--sua);font-size:14px;margin:14px 0 0}
.nova{border:1px solid var(--ouro);border-radius:16px;background:var(--jan);padding:18px 20px;display:grid;gap:14px;margin-bottom:12px}
.lis{padding:14px 20px;display:flex;flex-wrap:wrap;gap:10px;align-items:center}.lis>div{flex:1 1 200px;min-width:0}.lis b{font-size:17px;overflow-wrap:anywhere}.ok{color:#7be08d!important}
.duas{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:14px}
.nota{display:flex;flex-wrap:wrap;gap:12px;align-items:center;padding:14px 20px;margin-bottom:12px}.nota span{flex:1 1 220px}
dialog{color:var(--txt);background:var(--jan);border:1px solid var(--lin);border-radius:18px;padding:22px;width:min(520px,calc(100vw - 24px));max-height:calc(100vh - 32px);box-shadow:0 24px 70px #000a}dialog::backdrop{background:#000a}
dialog h2{margin-bottom:16px}
details{border-top:1px solid var(--lin);padding-top:6px}summary{cursor:pointer;min-height:44px;display:flex;align-items:center;justify-content:space-between;font-weight:600}summary::after{content:"+";font-size:22px;font-weight:400;color:var(--sua)}details[open]>summary::after{content:"–"}summary::-webkit-details-marker{display:none}
details>div{display:grid;gap:14px;padding:6px 0 12px}
fieldset{border:0;margin:0;padding:0}legend{color:var(--sua);font-size:14px;padding:0}
fieldset label{display:flex;align-items:center;gap:10px;color:var(--txt);font-size:16px;min-height:40px}fieldset input{width:20px;min-height:20px;height:20px}
.ir{display:flex;gap:10px}.ir button{white-space:nowrap}
dl{display:grid;grid-template-columns:auto 1fr;gap:6px 16px;margin:0;font-size:14px}dt{color:var(--sua)}dd{margin:0;overflow-wrap:anywhere}
.vazio{color:var(--sua);margin:6px 0}#login{max-width:380px;padding-top:12vh}#login .cx{padding:22px}#login h1{margin-bottom:18px}
#aviso{position:fixed;inset:auto auto 24px 50%;color:var(--txt);transform:translateX(-50%);background:#000e;border:1px solid var(--lin);border-radius:12px;padding:12px 20px;max-width:90vw;z-index:9;margin:0}
@media(max-width:760px){.tv{grid-template-columns:minmax(0,1fr)}#aviso{width:88vw}}
[hidden]{display:none!important}
#codigo{font-size:24px;letter-spacing:3px;text-transform:uppercase}
</style></head><body>
<main id="login" hidden><div class="cx"><h1>Painel do Órion</h1>
<form id="fLogin"><label>Senha do painel<input type="password" id="senha" autocomplete="current-password" required></label><button class="p">Entrar</button></form></div></main>
<main id="tudo" hidden>
<section><div class="cab"><div><h1>Minhas TVs</h1><p id="conta"></p></div><button id="bDet" class="p">Detectar nova TV</button><button id="bLigar">Adicionar TV</button></div>
<div id="testes"></div><div id="novas"></div><div id="aps"></div></section>
<section><div class="cab"><div><h2>Minhas listas</h2></div><button id="bLista">Nova lista</button></div><div id="ls"></div></section>
<div><button id="bSair">Sair do painel</button></div></main>
<dialog id="dLigar" aria-labelledby="tLigar"><h2 id="tLigar">Adicionar TV</h2><form id="fLigar"><p class="sub">Uma TV com o Órion aberto aparece aqui sozinha. Se não aparecer, use o código que ela mostra na tela.</p>
<label>Código da TV<input id="codigo" maxlength="9" autocomplete="off" required></label>
<label>Nome<input id="apNome" maxlength="40" placeholder="Ex.: TV da sala" required></label><label>Lista<select id="apLista"></select></label>
<div class="linha"><button class="p">Adicionar</button><button type="button" data-fecha="dLigar">Cancelar</button></div></form></dialog>
<dialog id="dDet" aria-labelledby="tDet"><h2 id="tDet">Detectar nova TV</h2><p class="sub">Deixe o Órion aberto na TV nova.</p><p id="detEstado" role="status"></p><div id="detAjuda" hidden><ol class="sub"><li>Confira se a TV está com internet.</li><li>Feche o Órion na TV e abra de novo.</li><li>No app, em Menu, toque em Atualizar o app.</li></ol></div><div id="detBloq"></div>
<div class="linha"><button type="button" class="p" id="bDetDeNovo">Procurar de novo</button><button type="button" id="bDetCod">Usar o código da TV</button><button type="button" data-fecha="dDet">Fechar</button></div></dialog>
<dialog id="dCtl" aria-labelledby="cTit"><h2 id="cTit"></h2><form id="fCtl"><p class="sub" id="cInfo"></p>
<label for="cCanal">Mudar o canal da TV<span class="ir"><input id="cCanal" placeholder="Número ou nome" autocomplete="off"><button type="button" id="cIr">Mudar</button></span></label>
<label>Nome da TV<input id="cNome" maxlength="40" required></label>
<label>Lista<select id="cLista"></select></label>
<details><summary>Ajustes do app</summary><div>
<div class="duas"><label>Modo do app<select id="cModo"><option value="1">Simplificado</option><option value="0">Completo</option></select></label>
<label>Canais do simplificado<select id="cFav"><option value="0">Todos</option><option value="1">Só favoritos</option></select></label>
<label>Nome do canal na tela<select id="cTempo"><option value="3">3 segundos</option><option value="5">5 segundos</option><option value="10">10 segundos</option><option value="20">20 segundos</option><option value="-1">Sempre</option><option value="0">Não mostrar</option></select></label>
<label>Qualidade do vídeo<select id="cQual"><option value="0">Automática</option><option value="1">4K (a máxima do canal)</option><option value="1080">Até 1080p</option><option value="720">Até 720p</option></select></label></div>
<fieldset><legend>Outras listas nesta TV</legend><div id="cExtras"></div></fieldset>
<div class="linha"><button type="button" id="cApp">Atualizar o app</button><button type="button" id="cRec">Baixar os canais de novo</button></div></div></details>
<details><summary>Detalhes do aparelho</summary><div><dl id="cDet"></dl></div></details>
<div class="linha"><button class="p">Salvar</button><button type="button" data-fecha="dCtl">Fechar</button><button type="button" class="x" id="cRem">Remover TV</button></div></form></dialog>
<dialog id="dLista" aria-labelledby="tLista"><h2 id="tLista"></h2><form id="fLista"><label id="cCola">Recebeu um link? Cole aqui e o resto se preenche sozinho<input id="lCola" autocomplete="off" inputmode="url" placeholder="http://servidor.com/get.php?username=…"></label>
<label>Nome<input id="lNome" maxlength="40" placeholder="Ex.: Casa 1" required></label>
<label>Tipo<select id="lTipo"><option value="1">Xtream Codes</option><option value="0">M3U / M3U8</option><option value="2">Portal / MAC</option></select></label>
<label id="cUrl"><span></span><input id="lUrl" autocomplete="off" inputmode="url"></label>
<label id="cArq">Ou envie o arquivo M3U (até 1,5 MB)<input id="lArq" type="file" accept=".m3u,.m3u8,.txt"></label>
<label id="cUsu">Usuário<input id="lUsu" autocomplete="off"></label><label id="cSen">Senha da lista<input id="lSen" type="password" autocomplete="new-password"></label>
<label id="cMac">MAC cadastrado no provedor<input id="lMac" placeholder="00:1A:79:00:00:00" maxlength="17"></label>
<fieldset id="cPara"><legend>Enviar para</legend><div id="lTvs"></div></fieldset>
<div class="linha"><button class="p" id="lSalvar">Salvar</button><button type="button" data-fecha="dLista">Cancelar</button><button type="button" class="x" id="lApa">Apagar lista</button></div></form></dialog>
<dialog id="dEnviar" aria-labelledby="tEnviar"><h2 id="tEnviar"></h2><form id="fEnviar"><p class="sub">A TV baixa a lista e troca sozinha. Ninguém precisa mexer nela.</p>
<fieldset><legend>Para quais TVs?</legend><div id="eTvs"></div></fieldset>
<div class="linha"><button class="p">Enviar</button><button type="button" data-fecha="dEnviar">Cancelar</button></div></form></dialog>
<div id="aviso" role="status" popover="manual"></div>
<script nonce="NONCE">
const $=i=>document.getElementById(i),TIPOS=["M3U","Xtream Codes","Portal / MAC"];let D=null,editando=null,paraTv=null,enviando=null,ctl=null,tAviso;
// Vai para a camada de cima, para não ficar escondido atrás de uma janela aberta
function aviso(t){const a=$("aviso");a.textContent=t;try{a.hidePopover()}catch{}try{a.showPopover()}catch{}clearTimeout(tAviso);tAviso=setTimeout(()=>{try{a.hidePopover()}catch{}},5000)}
async function api(m,c,b){let r;try{r=await fetch(c,{method:m,headers:b?{"content-type":"application/json"}:{},body:b&&JSON.stringify(b)})}catch{throw Error("Sem conexão com o painel.")}
const j=await r.json().catch(()=>({}));if(r.status===401&&c!=="/api/entrar"){document.querySelectorAll("dialog[open]").forEach(d=>d.close());$("tudo").hidden=true;$("login").hidden=false}if(!r.ok)throw Error(j.erro||"Não deu certo.");return j}
const faz=f=>async e=>{e?.preventDefault?.();const b=e?.submitter;if(b)b.disabled=true;try{await f(e)}catch(x){aviso(x.message)}finally{if(b)b.disabled=false}};
function el(t,o={},...f){const e=Object.assign(document.createElement(t),o);e.append(...f.filter(x=>x!==null&&x!==undefined&&x!==false));return e}
const ligada=a=>a.visto&&D.agora-a.visto<18e4;
// Android virtual usado nos testes do app
const deTeste=a=>/(AOSP|Android SDK|sdk_).*(x86|gphone)/i.test(a.modelo+" "+(a.info.nome||""));
const tempo=ms=>{const m=Math.max(0,Math.round(ms/6e4));return m<1?"menos de 1 min":m<60?m+" min":m<1440?Math.floor(m/60)+" h":Math.round(m/1440)+(m<2160?" dia":" dias")};
const novo=v=>{const n=x=>String(x).split(".").map(Number),a=n(v),b=n(D.ultima);for(let i=0;i<3;i++)if((a[i]||0)!==(b[i]||0))return(a[i]||0)<(b[i]||0);return false};
const velha=a=>D.ultima&&a.app&&novo(a.app);
function opcoes(s,v,nova){s.replaceChildren(el("option",{value:"",textContent:"Sem lista"}),...D.listas.map(l=>el("option",{value:l.id,textContent:l.nome})));if(nova)s.append(el("option",{value:"nova",textContent:"+ Nova lista…"}));s.value=v||""}
async function carregar(){D=await api("GET","/api/tudo");$("login").hidden=true;$("tudo").hidden=false;desenhar()}

const canalDe=a=>a.canal?(a.info.num?String(a.info.num).padStart(3,"0")+"  ":"")+a.canal:"";
const chega=T=>T.every(ligada)?"Chega em até 1 minuto.":T.some(ligada)?"As ligadas recebem em até 1 minuto; as outras, sozinhas, quando ligarem.":"A TV recebe sozinha quando ligar.";
async function enviar(id,tvs){const T=D.aparelhos.filter(a=>tvs.includes(a.id));await api("POST","/api/lista/"+id+"/enviar",{tvs});aviso("Lista enviada. "+chega(T));await carregar()}
const minhas=()=>D.aparelhos.filter(a=>!deTeste(a));
const caixa1=(a,marca)=>el("label",{},el("input",{type:"checkbox",value:a.id,checked:marca(a)}),a.nome);
function caixas(c,marca){const T=minhas(),L=T.map(a=>caixa1(a,marca));if(T.length>1){const t=el("input",{type:"checkbox",checked:T.every(marca)});t.dataset.todas="1";const I=L.map(l=>l.querySelector("input")),cada=()=>I;t.onchange=()=>cada().forEach(x=>x.checked=t.checked);L.forEach(l=>l.querySelector("input").onchange=()=>t.checked=cada().every(x=>x.checked));L.unshift(el("label",{},t,el("b",{textContent:"Todas as TVs"})))}
$(c).replaceChildren(...(L.length?L:[el("small",{className:"sub",textContent:"Nenhuma TV ainda."})]))}
const marcadas=c=>[...$(c).querySelectorAll("input:checked:not([data-todas])")].map(x=>x.value);
function abrirEnviar(l){enviando=l.id;$("tEnviar").textContent="Enviar "+l.nome;const T=minhas();caixas("eTvs",a=>T.length===1||a.lista===l.id);$("dEnviar").showModal()}
// Link completo de Xtream, com servidor, usuário e senha dentro
function lerLink(t){const x=/https?:\\/\\/\\S+/i.exec(t);if(!x)return null;let u;try{u=new URL(x[0])}catch{return null}
const m=/^(.*)\\/(get|player_api|xmltv)\\.php$/i.exec(u.pathname),us=u.searchParams.get("username"),se=u.searchParams.get("password");
if(m&&us&&se)return{tipo:1,url:u.origin+m[1],usuario:us,senha:se};if(/\\/(c\\/?|portal\\.php)$/i.test(u.pathname))return{tipo:2,url:x[0]};return{tipo:0,url:x[0]}}
async function trocar(a,v){await api("PUT","/api/aparelho/"+a.id,{nome:a.nome,lista:v});aviso(ligada(a)?"Lista enviada para "+a.nome+". Chega em até 1 minuto.":"Pronto. "+a.nome+" recebe a lista quando ligar.");await carregar()}
function cartao(a){const i=a.info,on=ligada(a),mal=on&&a.canal&&!a.sinal,erro=a.lista&&a.estado&&a.estado!=="ok",espera=a.lista&&!a.estado,s=el("select");
s.setAttribute("aria-label","Lista de "+a.nome);opcoes(s,a.lista,true);
s.onchange=faz(async()=>{const v=s.value;s.blur();if(v==="nova"){s.value=a.lista||"";formLista(null,a);return}try{await trocar(a,v)}catch(x){s.value=a.lista||"";throw x}});
const linha=on?[a.canal&&(a.sinal?null:"Sem sinal, tentando de novo"),i.video,a.canal&&a.sinal&&i.vel,a.canal&&i.desde&&"há "+tempo(D.agora-i.desde)].filter(Boolean).join(" · "):[a.visto?"Desligada há "+tempo(D.agora-a.visto):"Ainda não abriu o app",a.canal&&"último canal: "+a.canal].filter(Boolean).join(" · ");
return el("article",{className:"cx tv"+(on?"":" off")},el("div",{},el("div",{className:"nome"},el("span",{className:"luz"+(on?mal||erro?" mal":" on":"")}),a.nome),
on&&el("div",{className:"canal",textContent:canalDe(a)||"Nenhum canal aberto"}),linha&&el("small",{className:mal?"ruim":"",textContent:linha}),
erro&&el("small",{className:"ruim",textContent:"A lista deu erro: "+a.estado}),espera&&el("small",{textContent:on?"Enviando a lista para a TV…":"Lista enviada. A TV recebe sozinha quando ligar"}),a.lista&&a.estado==="ok"&&el("small",{className:"ok",textContent:"Lista recebida"})),
el("div",{className:"acao"},on?el("label",{},"Lista",s):s,el("button",{textContent:"Opções",onclick:()=>controlar(a)})))}

function controlar(a){ctl=a.id;const i=a.info;$("cTit").textContent=a.nome;$("fCtl").querySelectorAll("details").forEach(d=>d.open=false);
$("cNome").value=a.nome;opcoes($("cLista"),a.lista);$("cModo").value=i.modo===false?"0":"1";$("cFav").value=i.sf?"1":"0";$("cTempo").value=String(i.tempo??5);$("cQual").value=String(i.qual??0);$("cCanal").value="";
$("cExtras").replaceChildren(...(D.listas.length?D.listas.map(l=>el("label",{},el("input",{type:"checkbox",value:l.id,checked:a.extras.includes(l.id)}),l.nome)):[el("small",{textContent:"Cadastre outra lista primeiro."})]));
resumo();$("dCtl").showModal()}
function resumo(){const a=D.aparelhos.find(x=>x.id===ctl);if(!a)return;const i=a.info,on=ligada(a);$("cIr").disabled=!on;$("cCanal").disabled=!on;
$("cInfo").textContent=[on?canalDe(a)||"Ligada agora":"Desligada. O que você salvar vale quando ela ligar.",i.resp&&"Resposta da TV: "+i.resp].filter(Boolean).join(" · ");
$("cDet").replaceChildren(...[["Aparelho",[i.nome,i.nome!==a.modelo&&a.modelo].filter(Boolean).join(" · ")||a.modelo],["Órion",a.app&&a.app+(velha(a)?" (tem a "+D.ultima+")":"")],["Atualização",i.nome&&(i.auto?"Atualiza sozinha":"Pede confirmação na TV")],["Abre ao ligar a TV",i.inicio],["Android",i.android],["Canais",i.canais],["Internet",i.rede],["Tela",i.tela],["Memória livre",i.mem],["Espaço livre",i.disco],["Travadas neste canal",on?i.trav:null]].filter(x=>x[1]!==undefined&&x[1]!==null&&x[1]!=="").flatMap(([t,v])=>[el("dt",{textContent:t}),el("dd",{textContent:v})]))}
const antiga=()=>{const a=D.aparelhos.find(x=>x.id===ctl);if(a&&!a.info.nome){aviso("Essa TV precisa do Órion 1.5 para isso. Atualize pelo menu dela.");return true}};
const mandar=(tipo,valor,msg)=>faz(async()=>{if(antiga())return;await api("POST","/api/aparelho/"+ctl+"/ordem",{tipo,valor:valor?.()});aviso(msg)});

function desenharNovas(L){const at=document.activeElement;if(at&&$("novas").contains(at)&&/INPUT|SELECT/.test(at.tagName))return;const v={},w={};$("novas").querySelectorAll("input").forEach(x=>v[x.dataset.id]=x.value);$("novas").querySelectorAll("select").forEach(x=>w[x.dataset.id]=x.value);
$("novas").replaceChildren(...L.map(a=>{const n=el("input",{value:v[a.id]??(a.info.nome||""),maxLength:40,placeholder:"Ex.: TV do quarto"}),s=el("select");n.dataset.id=s.dataset.id=a.id;opcoes(s,w[a.id]??(D.listas.length===1?D.listas[0].id:""));
return el("div",{className:"nova"},el("div",{},el("h2",{textContent:"TV nova quer entrar"}),el("small",{className:"sub",textContent:[a.info.nome||a.modelo,"código "+a.codigo].join(" · ")})),
el("div",{className:"duas"},el("label",{},"Nome",n),el("label",{},"Lista",s)),el("div",{className:"linha"},el("button",{className:"p",textContent:"Aceitar",onclick:faz(async()=>{await api("POST","/api/aceitar",{id:a.id,nome:n.value,lista:s.value});aviso("TV aceita. Ela recebe a lista em até 1 minuto.");n.blur();await carregar()})}),
el("button",{className:"x",textContent:"Recusar",onclick:faz(async()=>{if(confirm("Recusar essa TV? Ela fica escondida. Dá para liberar depois em Detectar nova TV.")){await api("POST","/api/recusar",{id:a.id});await carregar()}})})))}))}

function desenhar(){const testes=[...D.aparelhos,...D.novas].filter(deTeste),T=D.aparelhos.filter(a=>!deTeste(a)),on=T.filter(ligada),off=T.filter(a=>!ligada(a)).sort((a,b)=>(b.visto||0)-(a.visto||0)),v=on.filter(velha);
$("conta").textContent=T.length?(on.length?on.length+" de "+T.length+(on.length===1?" ligada agora":" ligadas agora"):"Nenhuma ligada agora"):"";
$("testes").replaceChildren(...(testes.length?[el("div",{className:"cx nota"},el("span",{textContent:testes.length+(testes.length===1?" aparelho virtual ficou":" aparelhos virtuais ficaram")+" dos testes do app. Não são TVs suas."}),el("button",{textContent:"Limpar",onclick:faz(async()=>{for(const a of testes)await api("DELETE","/api/aparelho/"+a.id);aviso("Pronto, ficaram só as suas TVs.");await carregar()})}))]:[]),
...(v.length?[el("div",{className:"cx nota"},el("span",{textContent:"Órion "+D.ultima+" disponível para "+(v.length===1?v[0].nome:v.length+" TVs ligadas")+"."}),el("button",{textContent:"Atualizar",onclick:faz(async()=>{for(const a of v)if(a.info.nome)await api("POST","/api/aparelho/"+a.id+"/ordem",{tipo:"atualizar"});aviso("Pedido enviado. A TV pode pedir uma confirmação na tela.")})}))]:[]));
desenharNovas(D.novas.filter(a=>!deTeste(a)));if($("dCtl").open)resumo();
$("aps").replaceChildren(...on.map(cartao),...(off.length&&on.length?[el("p",{className:"grupo",textContent:"Desligadas"})]:[]),...off.map(cartao),...(T.length?[]:[el("p",{className:"vazio",textContent:"Nenhuma TV ainda. Abra o Órion em uma TV e ela aparece aqui."})]));
$("ls").replaceChildren(...(D.listas.length?D.listas.map(l=>{const n=T.filter(a=>a.lista===l.id||a.extras.includes(l.id)).map(a=>a.nome);return el("div",{className:"cx lis"},el("div",{},el("b",{textContent:l.nome}),el("small",{className:"sub",textContent:TIPOS[l.tipo]+" · "+(n.length?n.length>3?"em "+n.length+" TVs":"em "+n.join(", "):"nenhuma TV usando")})),
T.length>0&&el("button",{className:"p",textContent:T.length===1?"Enviar para a TV":"Enviar para as TVs",onclick:()=>abrirEnviar(l)}),el("button",{textContent:"Editar",onclick:()=>formLista(l)}))}):[el("p",{className:"vazio",textContent:"Nenhuma lista ainda. Toque em Nova lista para cadastrar a primeira."})]))}

function campos(){const t=+$("lTipo").value,ed=editando&&editando.tipo===t;$("cArq").hidden=t!==0;$("cUsu").hidden=$("cSen").hidden=t!==1;$("cMac").hidden=t!==2;
$("cUrl").firstElementChild.textContent=["Link da lista","Servidor","Endereço do portal"][t];$("lUrl").placeholder=ed&&t===0?"Em branco mantém a lista atual":["http://exemplo.com/lista.m3u","http://exemplo.com:8080","http://exemplo.com/c/"][t];
$("lSen").placeholder=ed?"Em branco mantém a atual":""}
function formLista(l,tv){editando=l||null;paraTv=tv||null;$("fLista").reset();$("tLista").textContent=l?"Editar lista":tv?"Nova lista para "+tv.nome:"Nova lista";$("lApa").hidden=!l;if(l){$("lNome").value=l.nome;$("lTipo").value=l.tipo;$("lUrl").value=l.url||"";$("lUsu").value=l.usuario||"";$("lMac").value=l.mac||""}campos();$("cCola").hidden=!!l;$("cPara").hidden=!!l||!minhas().length;const T=minhas();caixas("lTvs",a=>tv?a.id===tv.id:T.length===1);$("lSalvar").textContent=l||!T.length?"Salvar":"Salvar e enviar";$("dLista").showModal();(l?$("lNome"):$("lCola")).focus()}
$("lCola").oninput=()=>{const x=lerLink($("lCola").value);if(!x)return;$("lTipo").value=x.tipo;campos();$("lUrl").value=x.url;$("lUsu").value=x.usuario||"";$("lSen").value=x.senha||""};
$("fEnviar").onsubmit=faz(async()=>{const t=marcadas("eTvs");if(!t.length)throw Error("Escolha pelo menos uma TV.");await enviar(enviando,t);$("dEnviar").close()});
$("lTipo").onchange=campos;$("bLista").onclick=()=>formLista();
let busca=0;
function bloqueadas(){const L=(D.bloqueadas||[]).filter(a=>!deTeste(a));$("detBloq").replaceChildren(...(L.length?[el("p",{className:"sub",textContent:"TVs que foram recusadas. Libere para ela aparecer de novo:"}),...L.map(a=>el("div",{className:"linha",style:"align-items:center;margin:8px 0"},el("span",{textContent:a.info.nome||a.modelo||"TV",style:"flex:1"}),el("button",{type:"button",textContent:"Liberar",onclick:faz(async()=>{await api("DELETE","/api/aparelho/"+a.id);await detectar()})})))]:[]))}
// A TV fala com o painel a cada 30 segundos: procura por um pouco mais que isso
async function detectar(){const n=++busca,d=$("dDet");$("detAjuda").hidden=true;$("bDetDeNovo").hidden=true;$("detEstado").textContent="Procurando…";if(!d.open)d.showModal();
for(let v=0;v<15;v++){await carregar();if(n!==busca||!d.open)return;bloqueadas();if(D.novas.some(a=>!deTeste(a))){d.close();$("novas").scrollIntoView({behavior:"smooth",block:"center"});aviso("TV nova encontrada. Dê um nome e toque em Aceitar.");return}
await new Promise(r=>setTimeout(r,3000));if(n!==busca||!d.open)return}
$("detEstado").textContent="Nenhuma TV nova apareceu.";$("detAjuda").hidden=false;$("bDetDeNovo").hidden=false}
$("bDet").onclick=$("bDetDeNovo").onclick=faz(detectar);
$("bDetCod").onclick=()=>{$("dDet").close();$("bLigar").click()};
$("bLigar").onclick=()=>{$("fLigar").reset();opcoes($("apLista"),D.listas.length===1?D.listas[0].id:"");$("dLigar").showModal();$("codigo").focus()};
document.querySelectorAll("[data-fecha]").forEach(b=>b.onclick=()=>$(b.dataset.fecha).close());
$("fLogin").onsubmit=faz(async()=>{await api("POST","/api/entrar",{senha:$("senha").value});$("senha").value="";await carregar()});
$("fLigar").onsubmit=faz(async()=>{await api("POST","/api/ligar",{codigo:$("codigo").value,nome:$("apNome").value,lista:$("apLista").value});$("dLigar").close();aviso("TV adicionada.");await carregar()});
$("fLista").onsubmit=faz(async()=>{const a=$("lArq").files[0],t=+$("lTipo").value,tvs=editando?[]:marcadas("lTvs");if(a&&a.size>15e5)throw Error("Esse arquivo passa de 1,5 MB. Cole o link da lista em vez do arquivo: pelo link não há limite de tamanho.");const r=await api(editando?"PUT":"POST","/api/lista"+(editando?"/"+editando.id:""),{nome:$("lNome").value,tipo:t,url:$("lUrl").value,usuario:$("lUsu").value,senha:$("lSen").value,mac:$("lMac").value,arquivo:t===0&&a?await a.text():""});$("dLista").close();
if(tvs.length)await enviar(r.id,tvs);else{aviso(editando?"Lista salva. As TVs que usam ela recebem a mudança sozinhas.":"Lista salva. Use Enviar quando quiser colocar em uma TV.");await carregar()}});
$("lApa").onclick=faz(async()=>{if(confirm("Apagar a lista "+editando.nome+"?")){await api("DELETE","/api/lista/"+editando.id);$("dLista").close();await carregar()}});
$("fCtl").onsubmit=faz(async()=>{const a=D.aparelhos.find(x=>x.id===ctl),i=a.info,b={nome:$("cNome").value,lista:$("cLista").value,extras:[...$("cExtras").querySelectorAll("input:checked")].map(x=>+x.value)};
const j={simplificado:$("cModo").value==="1",soFavoritos:$("cFav").value==="1",tempoInfo:+$("cTempo").value,qualidade:+$("cQual").value};
if(i.nome&&(j.simplificado!==(i.modo!==false)||j.soFavoritos!==!!i.sf||j.tempoInfo!==(i.tempo??5)||j.qualidade!==(i.qual??0)))b.ajustes=j;
await api("PUT","/api/aparelho/"+ctl,b);$("dCtl").close();aviso(ligada(a)?"Salvo. A TV recebe em até 1 minuto.":"Salvo. Vale quando a TV ligar.");await carregar()});
$("cIr").onclick=mandar("canal",()=>$("cCanal").value,"Pedido enviado. A TV muda em até 1 minuto.");
$("cCanal").onkeydown=e=>{if(e.key==="Enter"){e.preventDefault();$("cIr").click()}};
$("cApp").onclick=mandar("atualizar",null,"Pedido enviado. A TV pode pedir uma confirmação na tela.");
$("cRec").onclick=mandar("recarregar",null,"Pedido enviado. A TV vai baixar os canais de novo.");
$("cRem").onclick=faz(async()=>{if(confirm("Remover esta TV do painel? Os canais que já estão nela continuam lá. Se o app for aberto de novo, ela volta a aparecer como nova.")){await api("DELETE","/api/aparelho/"+ctl);$("dCtl").close();await carregar()}});
$("bSair").onclick=faz(async()=>{await api("POST","/api/sair");location.reload()});
setInterval(()=>{if(!$("tudo").hidden&&!document.hidden&&!document.activeElement?.matches("select"))carregar().catch(()=>{})},15000);
carregar().catch(()=>{$("login").hidden=false;$("senha").focus()});
</script></body></html>`;
