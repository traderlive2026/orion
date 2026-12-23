export const PAGINA = `<!doctype html>
<html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Painel do Órion</title>
<style nonce="NONCE">
:root{--jan:#262629;--lat:#1b1b1d;--lin:#ffffff24;--azul:#0a6cdb;--txt:#f5f5f7;--sua:#b4b4ba;--ouro:#e9c46a}
*{box-sizing:border-box}
html{background:#0d0f16}
body{margin:0;min-height:100vh;background:linear-gradient(#343e58,#0d0f16) fixed;color:var(--txt);font:16px/1.45 -apple-system,BlinkMacSystemFont,Inter,"Segoe UI",Roboto,sans-serif;padding:24px 16px}
main{max-width:920px;margin:0 auto;display:grid;gap:20px}
.jan{background:var(--jan);border:1px solid var(--lin);border-radius:14px;overflow:hidden;box-shadow:0 18px 50px #0006}
.barra{display:flex;align-items:center;gap:8px;padding:12px 16px;border-bottom:1px solid var(--lin);font-weight:600}
.barra span{flex:1}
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
.nova{border:1px solid var(--ouro);border-radius:10px;padding:14px;margin-bottom:12px;display:grid;gap:12px}
fieldset{border:1px solid var(--lin);border-radius:8px;margin:0;padding:10px 12px}legend{color:var(--sua);font-size:14px;padding:0 6px}
fieldset label{display:flex;align-items:center;gap:10px;color:var(--txt);font-size:16px;min-height:40px}fieldset input{width:20px;min-height:20px;height:20px}
.duas{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:14px}label .linha{flex-wrap:nowrap}label .linha button{white-space:nowrap}#fCtl{border-bottom:1px solid var(--lin);padding-bottom:18px;margin-bottom:6px}#fCtl b{font-size:19px}#fCtl>small{color:var(--sua)}
.item.tv{display:block}.item.tv .topo{display:flex;flex-wrap:wrap;gap:10px;align-items:center}.item.tv .topo>div{flex:1 1 200px;min-width:0}
.item b{font-size:18px}.dados{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(170px,46%),1fr));gap:10px;margin:12px 0 2px}.dados div{background:var(--lat);border-radius:9px;padding:9px 12px;min-width:0}
.dados span{display:block;color:var(--sua);font-size:13px}.dados strong{display:block;font-weight:600;font-size:15px;overflow-wrap:anywhere}.dados .ruim{color:#ffb3ae}.apagada .dados{opacity:.55}
#geral{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:12px}#geral div{background:var(--jan);border:1px solid var(--lin);border-radius:12px;padding:14px 16px}#geral strong{display:block;font-size:26px;line-height:1.2}#geral span{color:var(--sua);font-size:14px}#geral .ruim{color:#ffb3ae}
.vazio{color:var(--sua);margin:6px 0}
#aviso{position:fixed;left:50%;bottom:24px;transform:translateX(-50%);background:#000d;border:1px solid var(--lin);border-radius:10px;padding:12px 20px;max-width:90vw}
@media(max-width:560px){.item button{padding:9px 12px}.item select{flex:1 1 100%}#aviso{width:88vw}}
[hidden]{display:none!important}
#codigo{font-size:24px;letter-spacing:3px;text-transform:uppercase}
</style></head><body>
<main id="login" hidden><section class="jan"><div class="barra"><span>Painel do Órion</span></div><div class="corpo">
<form id="fLogin"><label>Senha do painel<input type="password" id="senha" autocomplete="current-password" required></label><button class="p">Entrar</button></form></div></section></main>
<main id="tudo" hidden>
<div id="geral"></div>
<section class="jan"><div class="barra"><span>Aparelhos <em id="conta"></em></span><button id="bLigar">Usar código</button></div><div class="corpo">
<div id="novas"></div>
<form id="fLigar" hidden><label>Código que aparece na TV<input id="codigo" maxlength="9" autocomplete="off" required></label>
<label>Nome<input id="apNome" maxlength="40" placeholder="Ex.: TV da sala" required></label><label>Lista<select id="apLista"></select></label>
<div class="linha"><button class="p">Ligar</button><button type="button" data-fecha="fLigar">Cancelar</button></div></form>
<form id="fCtl" hidden><b id="cTit"></b><small id="cInfo"></small>
<label>Nome<input id="cNome" maxlength="40" required></label>
<label>Lista principal<select id="cLista"></select></label>
<fieldset><legend>Outras listas nesta TV</legend><div id="cExtras"></div></fieldset>
<div class="duas"><label>Modo do app<select id="cModo"><option value="1">Simplificado</option><option value="0">Completo</option></select></label>
<label>Canais do simplificado<select id="cFav"><option value="0">Todos</option><option value="1">Só favoritos</option></select></label>
<label>Informações do canal<select id="cTempo"><option value="3">3 segundos</option><option value="5">5 segundos</option><option value="10">10 segundos</option><option value="20">20 segundos</option><option value="-1">Sempre</option><option value="0">Não mostrar</option></select></label>
<label>Qualidade do vídeo<select id="cQual"><option value="0">Automática</option><option value="1">Sempre a máxima</option><option value="1080">Até 1080p</option><option value="720">Até 720p</option></select></label></div>
<div class="linha"><button class="p">Salvar</button><button type="button" data-fecha="fCtl">Fechar</button></div>
<label>Colocar a TV no canal (número ou nome)<span class="linha"><input id="cCanal" placeholder="Ex.: 3 ou Cultura" autocomplete="off"><button type="button" id="cIr">Ir para o canal</button></span></label>
<div class="linha"><button type="button" id="cApp">Atualizar o app</button><button type="button" id="cRec">Recarregar canais</button><button type="button" class="x" id="cRem">Remover TV</button></div></form><div id="aps"></div></div></section>
<section class="jan"><div class="barra"><span>Minhas listas</span><button id="bLista">Nova lista</button></div><div class="corpo">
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
const tempo=ms=>{const m=Math.max(0,Math.round(ms/6e4));return m<1?"menos de 1 min":m<60?m+" min":Math.floor(m/60)+" h "+m%60+" min"};
function quando(a){const v=a.visto;if(!v)return"Ainda não abriu o app";const m=Math.round((D.agora-v)/6e4);return ligada(a)?"Ligada agora":m<60?"Visto há "+m+" min":m<1440?"Visto há "+Math.round(m/60)+" h":"Visto há "+Math.round(m/1440)+" dia(s)"}
function opcoes(s,v){s.replaceChildren(el("option",{value:"",textContent:"Sem lista"}),...D.listas.map(l=>el("option",{value:l.id,textContent:l.nome})));s.value=v||""}
async function carregar(){D=await api("GET","/api/tudo");$("login").hidden=true;$("tudo").hidden=false;desenhar()}
const novo=v=>{const n=x=>String(x).split(".").map(Number),a=n(v),b=n(D.ultima);for(let i=0;i<3;i++)if((a[i]||0)!==(b[i]||0))return(a[i]||0)<(b[i]||0);return false};
let ctl=null;
function controlar(a){ctl=a.id;$("fCtl").hidden=false;$("cTit").textContent=a.nome;const i=a.info;
$("cNome").value=a.nome;opcoes($("cLista"),a.lista);$("cModo").value=i.modo===false?"0":"1";$("cFav").value=i.sf?"1":"0";$("cTempo").value=String(i.tempo??5);$("cQual").value=String(i.qual??0);$("cCanal").value="";
$("cExtras").replaceChildren(...(D.listas.length?D.listas.map(l=>el("label",{},el("input",{type:"checkbox",value:l.id,checked:a.extras.includes(l.id)}),l.nome)):[el("small",{textContent:"Cadastre outra lista primeiro."})]));
resumo();$("fCtl").scrollIntoView({block:"nearest"})}
function resumo(){const a=D.aparelhos.find(x=>x.id===ctl);if(!a||$("fCtl").hidden)return;const i=a.info;$("cInfo").textContent=[a.modelo,i.android&&"Android "+i.android,i.tela&&"Tela "+i.tela,a.canal&&"Canal: "+a.canal,i.auto?"Atualiza sozinha":"Atualização precisa de confirmação na TV",i.resp&&"Última resposta: "+i.resp].filter(Boolean).join(" · ")}
const antiga=()=>{const a=D.aparelhos.find(x=>x.id===ctl);if(a&&!a.info.nome){aviso("Essa TV precisa do Órion 1.5 para isso. Atualize pelo menu dela.");return true}};
const mandar=(tipo,valor,msg)=>faz(async()=>{if(antiga())return;await api("POST","/api/aparelho/"+ctl+"/ordem",{tipo,valor:valor?.()});aviso(msg)});
function desenharNovas(){const at=document.activeElement;if(at&&$("novas").contains(at)&&/INPUT|SELECT/.test(at.tagName))return;const v={};$("novas").querySelectorAll("input").forEach(x=>v[x.dataset.id]=x.value);
$("novas").replaceChildren(...D.novas.map(a=>{const n=el("input",{value:v[a.id]??(a.info.nome||""),maxLength:40,placeholder:"Ex.: TV do quarto"}),s=el("select");n.dataset.id=a.id;opcoes(s,D.listas.length===1?D.listas[0].id:"");
return el("div",{className:"nova"},el("div",{},el("b",{textContent:"TV nova: "+(a.info.nome||a.modelo)}),el("br"),el("small",{className:"vazio",textContent:[a.modelo,a.info.android&&"Android "+a.info.android,"código "+a.codigo,"aguardando você aceitar"].filter(Boolean).join(" · ")})),
el("div",{className:"duas"},el("label",{},"Nome",n),el("label",{},"Lista",s)),el("div",{className:"linha"},el("button",{className:"p",textContent:"Aceitar",onclick:faz(async()=>{await api("POST","/api/aceitar",{id:a.id,nome:n.value,lista:s.value});aviso("TV aceita. Ela recebe a lista em até 1 minuto.");n.blur();await carregar()})}),
el("button",{className:"x",textContent:"Recusar",onclick:faz(async()=>{if(confirm("Recusar essa TV? Ela não aparece mais, a não ser que peça de novo.")){await api("POST","/api/recusar",{id:a.id});await carregar()}})})))}))}
function geral(){const L=D.aparelhos.filter(ligada),c=(n,t,r)=>el("div",{},el("strong",{className:r?"ruim":"",textContent:n}),el("span",{textContent:t})),mal=L.filter(a=>a.canal&&!a.sinal).length,v=D.ultima?D.aparelhos.filter(a=>a.app&&novo(a.app)).length:0;
$("geral").replaceChildren(c(L.length+" de "+D.aparelhos.length,"TVs ligadas agora"),c(mal,"sem sinal",mal),c(D.novas.length,"TVs novas esperando"),c(D.listas.length,"listas cadastradas"),c(D.ultima||"?",v?v+" TV(s) para atualizar":"versão mais nova do Órion"))}
function desenhar(){geral();desenharNovas();resumo();const n=D.aparelhos.filter(ligada).length;$("conta").textContent=D.aparelhos.length?n+" de "+D.aparelhos.length+(n===1?" ligada":" ligadas"):"";

$("aps").replaceChildren(...(D.aparelhos.length?D.aparelhos.map(a=>{const s=el("select");s.setAttribute("aria-label","Lista de "+a.nome);opcoes(s,a.lista);
s.onchange=faz(async()=>{await api("PUT","/api/aparelho/"+a.id,{nome:a.nome,lista:s.value});aviso("Lista enviada. A TV recebe em até 1 minuto, se estiver ligada, ou ao abrir o app.");await carregar()});
const ruim=a.estado&&a.estado!=="ok";
const i=a.info,on=ligada(a),mal=on&&a.canal&&!a.sinal,q=(t,v,r)=>v===undefined||v===null||v===""?null:el("div",{},el("span",{textContent:t}),el("strong",{className:r?"ruim":"",textContent:v}));
return el("div",{className:"item tv"+(on?"":" apagada")},el("div",{className:"topo"},el("div",{},el("b",{},el("span",{className:"luz"+(on?mal||ruim?" mal":" on":"")}),a.nome),el("small",{textContent:quando(a)})),s,el("button",{textContent:"Controlar",onclick:()=>controlar(a)})),
el("div",{className:"dados"},...[q(on?"Assistindo":"Último canal",a.canal&&(i.num?i.num+" · ":"")+a.canal),on&&a.canal?q("Sinal",a.sinal?"Bom":"Sem sinal",!a.sinal):null,on?q("Neste canal há",i.desde&&tempo(D.agora-i.desde)):null,q("Vídeo",i.video),on?q("Velocidade",i.vel):null,on&&i.trav!==undefined?q("Travadas neste canal",i.trav,i.trav>5):null,
q("Lista",a.lista?ruim?"Erro: "+a.estado:a.estado?"Recebida":"Aguardando a TV":i.lista?i.lista+" (cadastrada na TV)":"Sem lista",ruim),q("Canais",i.canais),q("Modo",i.modo===undefined?null:i.modo?"Simplificado":"Completo"),q("Rede",i.rede),q("Memória livre",i.mem),q("Espaço livre",i.disco),q("Tela",i.tela),q("Aparelho",[i.nome,i.nome!==a.modelo&&a.modelo].filter(Boolean).join(" · ")||a.modelo),q("Android",i.android),
q("Órion",a.app&&a.app+(D.ultima&&novo(a.app)?" (tem a "+D.ultima+")":""),D.ultima&&a.app&&novo(a.app))].filter(Boolean)))}):[el("p",{className:"vazio",textContent:"Nenhuma TV ainda. Instale o Órion 1.5 em uma TV, abra o app, e ela aparece aqui."})]));
$("ls").replaceChildren(...(D.listas.length?D.listas.map(l=>el("div",{className:"item"},el("div",{},el("b",{textContent:l.nome}),el("small",{textContent:[TIPOS[l.tipo],l.temArquivo?"arquivo enviado":l.url,(n=>n?"em uso em "+n+(n>1?" TVs":" TV"):"nenhuma TV usando")(D.aparelhos.filter(a=>a.lista===l.id||a.extras.includes(l.id)).length),"alterada em "+new Date(l.mudou).toLocaleString("pt-BR",{dateStyle:"short",timeStyle:"short"})].filter(Boolean).join(" · ")})),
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
$("fCtl").onsubmit=faz(async()=>{const a=D.aparelhos.find(x=>x.id===ctl),i=a.info,b={nome:$("cNome").value,lista:$("cLista").value,extras:[...$("cExtras").querySelectorAll("input:checked")].map(x=>+x.value)};
const j={simplificado:$("cModo").value==="1",soFavoritos:$("cFav").value==="1",tempoInfo:+$("cTempo").value,qualidade:+$("cQual").value};
if(i.nome&&(j.simplificado!==(i.modo!==false)||j.soFavoritos!==!!i.sf||j.tempoInfo!==(i.tempo??5)||j.qualidade!==(i.qual??0)))b.ajustes=j;
await api("PUT","/api/aparelho/"+ctl,b);$("fCtl").hidden=true;aviso("Salvo. A TV recebe em até 1 minuto, se estiver ligada.");await carregar()});
$("cIr").onclick=mandar("canal",()=>$("cCanal").value,"Pedido enviado. A TV muda em até 1 minuto.");
$("cApp").onclick=mandar("atualizar",null,"Pedido enviado. Veja a resposta da TV em até 1 minuto.");
$("cRec").onclick=mandar("recarregar",null,"Pedido enviado. A TV vai baixar os canais de novo.");
$("cRem").onclick=faz(async()=>{if(confirm("Remover esta TV do painel? Os canais que já estão nela continuam lá. Se o app for aberto de novo, ela volta a aparecer como nova.")){await api("DELETE","/api/aparelho/"+ctl);$("fCtl").hidden=true;await carregar()}});
$("bSair").onclick=faz(async()=>{await api("POST","/api/sair");location.reload()});
setInterval(()=>{if(!$("tudo").hidden&&!document.hidden&&!document.activeElement?.matches("select"))carregar().catch(()=>{})},15000);
carregar().catch(()=>{$("login").hidden=false;$("senha").focus()});
</script></body></html>`;
