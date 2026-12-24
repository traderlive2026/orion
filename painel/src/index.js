// Painel privado do Órion. Segredos no Cloudflare: SENHA (sua senha) e CHAVE (cifra as listas).
import { PAGINA } from "./pagina.js";

const VERSAO_APP = "https://raw.githubusercontent.com/traderlive2026/orion/main/dist/versao.json";
const DIA = 86_400_000, MIN = 60_000;
const ALFABETO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
const LIMITE_ARQUIVO = 1_500_000;
const txt = new TextEncoder();

const json = (o, status = 200, h = {}) =>
  new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", ...h } });
const erro = (m, s = 400) => json({ erro: m }, s);
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");
const sha = async (s) => hex(await crypto.subtle.digest("SHA-256", txt.encode(s)));

async function hmac(chave, s) {
  const k = await crypto.subtle.importKey("raw", txt.encode(chave), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", k, txt.encode(s)));
}
/** Compara sem revelar pelo tempo onde está a diferença. */
async function igual(env, a, b) {
  const [x, y] = await Promise.all([hmac(env.CHAVE, a), hmac(env.CHAVE, b)]);
  let d = 0;
  for (let i = 0; i < x.length; i++) d |= x.charCodeAt(i) ^ y.charCodeAt(i);
  return d === 0;
}

// ---- cifra das listas (AES-GCM)
const cifra = async (env) =>
  crypto.subtle.importKey("raw", await crypto.subtle.digest("SHA-256", txt.encode("listas:" + env.CHAVE)), "AES-GCM", false, ["encrypt", "decrypt"]);
async function cifrar(env, bytes) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const c = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await cifra(env), bytes));
  const r = new Uint8Array(12 + c.length);
  r.set(iv); r.set(c, 12);
  return r;
}
async function decifrar(env, blob) {
  const b = new Uint8Array(blob);
  return new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv: b.slice(0, 12) }, await cifra(env), b.slice(12)));
}
const abrir = async (env, blob) => JSON.parse(new TextDecoder().decode(await decifrar(env, blob)));

/** Link completo de Xtream ("…/get.php?username=…&password=…"): separa servidor, usuário e senha. */
function lerLink(t) {
  let u;
  try { u = new URL(t); } catch { return null; }
  const m = /^(.*)\/(get|player_api|xmltv)\.php$/i.exec(u.pathname), usuario = u.searchParams.get("username"), senha = u.searchParams.get("password");
  return m && usuario && senha ? { url: u.origin + m[1], usuario, senha } : null;
}

// ---- limite de tentativas
async function passou(env, quem, max, janela) {
  const agora = Date.now();
  await env.BD.prepare("DELETE FROM tentativa WHERE quando < ?").bind(agora - DIA).run();
  const { n } = await env.BD.prepare("SELECT COUNT(*) n FROM tentativa WHERE quem=? AND quando>?").bind(quem, agora - janela).first();
  if (n >= max) return true;
  await env.BD.prepare("INSERT INTO tentativa(quem,quando) VALUES(?,?)").bind(quem, agora).run();
  return false;
}

// ---- sessão do painel
const assinatura = (env, ate) => hmac(env.CHAVE + "|" + env.SENHA, "sessao:" + ate);
async function logado(req, env) {
  const c = /(?:^|;\s*)__Host-orion=(\d+)\.([0-9a-f]{64})/.exec(req.headers.get("cookie") || "");
  return !!c && Number(c[1]) > Date.now() && (await igual(env, c[2], await assinatura(env, c[1])));
}
const biscoito = (v, s) => `__Host-orion=${v}; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=${s}`;

export default {
  async fetch(req, env) {
    if (!env.SENHA || !env.CHAVE) return new Response("Painel ainda não configurado.", { status: 503 });
    try {
      return await rota(req, env, new URL(req.url));
    } catch (e) {
      console.error(e.message);
      return erro("Algo deu errado no painel.", 500);
    }
  },
};

async function rota(req, env, url) {
  const c = url.pathname, m = req.method;
  if (c === "/" && m === "GET") {
    const n = hex(crypto.getRandomValues(new Uint8Array(16)));
    return new Response(PAGINA.replaceAll("NONCE", n), {
      headers: {
        "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "x-robots-tag": "noindex, nofollow",
        "content-security-policy": `default-src 'none'; style-src 'nonce-${n}'; script-src 'nonce-${n}'; connect-src 'self'; form-action 'none'; base-uri 'none'; frame-ancestors 'none'`,
        "referrer-policy": "no-referrer", "x-content-type-options": "nosniff", "strict-transport-security": "max-age=31536000",
      },
    });
  }
  if (c === "/robots.txt") return new Response("User-agent: *\nDisallow: /\n");
  if (c.startsWith("/tv/")) return tv(req, env, url);
  if (!c.startsWith("/api/")) return erro("Não encontrado.", 404);

  if (m !== "GET" && req.headers.get("origin") !== url.origin) return erro("Origem recusada.", 403);
  const ip = req.headers.get("cf-connecting-ip") || "local";
  if (c === "/api/entrar" && m === "POST") {
    if (await passou(env, "login:" + ip, 6, 15 * MIN)) return erro("Muitas tentativas. Espere 15 minutos.", 429);
    const { senha } = await req.json();
    if (typeof senha !== "string" || !(await igual(env, senha, env.SENHA))) return erro("Senha incorreta.", 401);
    await env.BD.prepare("DELETE FROM tentativa WHERE quem=?").bind("login:" + ip).run();
    const ate = String(Date.now() + 30 * DIA);
    return json({ ok: true }, 200, { "set-cookie": biscoito(`${ate}.${await assinatura(env, ate)}`, 30 * 86_400) });
  }
  if (!(await logado(req, env))) return erro("Entre no painel.", 401);
  if (c === "/api/sair" && m === "POST") return json({ ok: true }, 200, { "set-cookie": biscoito("", 0) });
  return painel(req, env, c, m);
}

// ---------------------------------------------------------------- rotas do painel (só com senha)

async function painel(req, env, c, m) {
  const bd = env.BD;
  if (c === "/api/tudo" && m === "GET") {
    const l = (await bd.prepare("SELECT id,nome,tipo,dados,mudou,arquivo IS NOT NULL temArquivo FROM lista ORDER BY nome").all()).results;
    const listas = [];
    for (const x of l) {
      const d = await abrir(env, x.dados);
      // A senha da lista nunca volta para a tela
      listas.push({ id: x.id, nome: x.nome, tipo: x.tipo, mudou: x.mudou, temArquivo: !!x.temArquivo, url: x.tipo === 0 ? "" : d.url, usuario: d.usuario, mac: d.mac });
    }
    const aparelhos = (await bd.prepare("SELECT a.id,a.nome,a.modelo,a.lista,a.visto,a.app,a.estado,s.canal,s.sinal FROM aparelho a LEFT JOIN situacao s ON s.id=a.id WHERE a.codigo IS NULL ORDER BY a.nome").all()).results;
    const ler = (t, p) => { try { return JSON.parse(t) ?? p; } catch { return p; } };
    const extra = new Map((await bd.prepare("SELECT a.id, i.dados, c.extras FROM aparelho a LEFT JOIN info i ON i.id=a.id LEFT JOIN controle c ON c.id=a.id").all()).results.map((x) => [x.id, x]));
    for (const a of aparelhos) { a.info = ler(extra.get(a.id)?.dados, {}); a.extras = ler(extra.get(a.id)?.extras, []); }
    // TVs que instalaram o app e esperam sua aprovação
    const novas = (await bd.prepare("SELECT id,modelo,codigo,visto,app FROM aparelho WHERE codigo IS NOT NULL AND codigo NOT LIKE 'X:%' AND expira>? ORDER BY visto DESC LIMIT 50").bind(Date.now()).all()).results;
    for (const a of novas) { a.info = ler(extra.get(a.id)?.dados, {}); a.codigo = a.codigo.slice(0, 4) + "-" + a.codigo.slice(4); }
    // Recusadas ficam escondidas; aparecem só na busca, para poder liberar
    const bloqueadas = (await bd.prepare("SELECT id,modelo,visto FROM aparelho WHERE codigo LIKE 'X:%' ORDER BY visto DESC LIMIT 20").all()).results;
    for (const a of bloqueadas) a.info = ler(extra.get(a.id)?.dados, {});
    let ultima = "";
    try { ultima = (await (await fetch(VERSAO_APP, { cf: { cacheTtl: 300 }, signal: AbortSignal.timeout(3000) })).json()).nome; } catch {}
    return json({ listas, aparelhos, novas, bloqueadas, ultima, agora: Date.now() });
  }

  if (c === "/api/ligar" && m === "POST") {
    const b = await req.json();
    const cod = String(b.codigo || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
    const nome = String(b.nome || "").trim().slice(0, 40);
    if (!nome) return erro("Dê um nome ao aparelho.");
    const r = await bd.prepare("UPDATE aparelho SET nome=?, lista=?, codigo=NULL, expira=NULL WHERE codigo=? AND expira>?")
      .bind(nome, Number(b.lista) || null, cod, Date.now()).run();
    return r.meta.changes ? json({ ok: true }) : erro("Código não encontrado ou vencido. Gere outro na TV.", 404);
  }

  if (c === "/api/aceitar" && m === "POST") {
    const b = await req.json();
    const nome = String(b.nome || "").trim().slice(0, 40);
    if (!nome) return erro("Dê um nome à TV.");
    const x = await bd.prepare("UPDATE aparelho SET nome=?, lista=?, codigo=NULL, expira=NULL WHERE id=? AND codigo IS NOT NULL AND codigo NOT LIKE 'X:%'")
      .bind(nome, Number(b.lista) || null, String(b.id)).run();
    return x.meta.changes ? json({ ok: true }) : erro("Essa TV não está mais esperando.", 404);
  }
  if (c === "/api/recusar" && m === "POST") {
    const { id } = await req.json();
    await bd.prepare("UPDATE aparelho SET codigo='X:'||id, expira=? WHERE id=? AND codigo IS NOT NULL").bind(Date.now() + 3650 * DIA, String(id)).run();
    return json({ ok: true });
  }

  let r = /^\/api\/aparelho\/([0-9a-f]{32})\/ordem$/.exec(c);
  if (r && m === "POST") {
    const b = await req.json();
    const valor = String(b.valor || "").trim().slice(0, 80);
    if (!["atualizar", "recarregar", "canal"].includes(b.tipo) || (b.tipo === "canal" && !valor)) return erro("Ordem inválida.");
    const o = JSON.stringify({ tipo: b.tipo, valor, quando: Date.now() });
    await bd.prepare("INSERT INTO controle(id,ordem,ordemN) VALUES(?,?,1) ON CONFLICT(id) DO UPDATE SET ordem=excluded.ordem, ordemN=ordemN+1").bind(r[1], o).run();
    return json({ ok: true });
  }

  r = /^\/api\/aparelho\/([0-9a-f]{32})$/.exec(c);
  if (r && m === "PUT") {
    const b = await req.json();
    const nome = String(b.nome || "").trim().slice(0, 40);
    if (!nome) return erro("Dê um nome ao aparelho.");
    await bd.prepare("UPDATE aparelho SET nome=?, lista=?, estado=CASE WHEN lista IS ? THEN estado ELSE NULL END WHERE id=? AND codigo IS NULL")
      .bind(nome, Number(b.lista) || null, Number(b.lista) || null, r[1]).run();
    if (Array.isArray(b.extras)) {
      const e = JSON.stringify([...new Set(b.extras.map(Number).filter((x) => x > 0))].slice(0, 10));
      await bd.prepare("INSERT INTO controle(id,extras) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET extras=excluded.extras").bind(r[1], e).run();
    }
    if (b.ajustes) {
      const j = { simplificado: !!b.ajustes.simplificado, soFavoritos: !!b.ajustes.soFavoritos, tempoInfo: Number(b.ajustes.tempoInfo), qualidade: Number(b.ajustes.qualidade) };
      if (![0, 3, 5, 10, 20, -1].includes(j.tempoInfo) || ![0, 1, 720, 1080].includes(j.qualidade)) return erro("Ajuste inválido.");
      await bd.prepare("INSERT INTO controle(id,ajustes,ajustesN) VALUES(?,?,1) ON CONFLICT(id) DO UPDATE SET ajustes=excluded.ajustes, ajustesN=ajustesN+1").bind(r[1], JSON.stringify(j)).run();
    }
    return json({ ok: true });
  }
  if (r && m === "DELETE") {
    await bd.batch([bd.prepare("DELETE FROM aparelho WHERE id=?").bind(r[1]), ...["situacao", "info", "controle"].map((t) => bd.prepare(`DELETE FROM ${t} WHERE id=?`).bind(r[1]))]);
    return json({ ok: true });
  }

  // Manda a lista para as TVs escolhidas. A versão nova faz baixar de novo quem já tinha a lista, mesmo que tenha dado erro
  r = /^\/api\/lista\/(\d+)\/enviar$/.exec(c);
  if (r && m === "POST") {
    const id = Number(r[1]), b = await req.json();
    const tvs = Array.isArray(b.tvs) ? [...new Set(b.tvs.map(String))].filter((x) => /^[0-9a-f]{32}$/.test(x)).slice(0, 50) : [];
    if (!tvs.length) return erro("Escolha pelo menos uma TV.");
    if (!(await bd.prepare("SELECT id FROM lista WHERE id=?").bind(id).first())) return erro("Lista não encontrada.", 404);
    await bd.batch([
      bd.prepare("UPDATE lista SET versao=versao+1 WHERE id=?").bind(id),
      ...tvs.map((t) => bd.prepare("UPDATE aparelho SET lista=? WHERE id=? AND codigo IS NULL").bind(id, t)),
      bd.prepare("UPDATE aparelho SET estado=NULL WHERE lista=?").bind(id),
    ]);
    return json({ ok: true });
  }

  r = /^\/api\/lista\/(\d+)\/todas$/.exec(c);
  if (r && m === "POST") {
    if (!(await bd.prepare("SELECT id FROM lista WHERE id=?").bind(Number(r[1])).first())) return erro("Lista não encontrada.", 404);
    await bd.prepare("UPDATE aparelho SET estado=CASE WHEN lista IS ? THEN estado ELSE NULL END, lista=? WHERE codigo IS NULL").bind(Number(r[1]), Number(r[1])).run();
    return json({ ok: true });
  }

  r = /^\/api\/lista(?:\/(\d+))?$/.exec(c);
  if (r && (m === "POST" || m === "PUT")) {
    const b = await req.json();
    const antiga = r[1] ? await bd.prepare("SELECT * FROM lista WHERE id=?").bind(Number(r[1])).first() : null;
    if (r[1] && !antiga) return erro("Lista não encontrada.", 404);
    const antes = antiga ? await abrir(env, antiga.dados) : {};
    const s = (k, n) => String(b[k] ?? "").trim().slice(0, n);
    let tipo = Number(b.tipo);
    const nome = s("nome", 40);
    const d = { url: s("url", 2000), usuario: s("usuario", 200), senha: s("senha", 200), mac: s("mac", 17).toUpperCase() };
    const link = tipo === 2 || b.arquivo ? null : lerLink(d.url);
    if (link) { Object.assign(d, link); tipo = 1; }
    const mesmo = antiga && antiga.tipo === tipo;
    if (![0, 1, 2].includes(tipo)) return erro("Tipo inválido.");
    if (!nome) return erro("Dê um nome à lista.");
    // Campos secretos em branco mantêm o que já estava salvo
    if (mesmo && !d.senha) d.senha = antes.senha;
    let arquivo = null;
    if (tipo === 0) {
      if (typeof b.arquivo === "string" && b.arquivo) {
        const bytes = txt.encode(b.arquivo);
        if (bytes.length > LIMITE_ARQUIVO) return erro("Esse arquivo passa de 1,5 MB. Cole o link da lista em vez do arquivo: pelo link não há limite de tamanho.");
        if (!b.arquivo.includes("#EXTINF")) return erro("Esse arquivo não parece uma lista M3U.");
        arquivo = await cifrar(env, bytes); d.url = "";
      } else if (!d.url) {
        if (!mesmo) return erro("Falta o link ou o arquivo M3U.");
        d.url = antes.url; arquivo = antiga.arquivo && new Uint8Array(antiga.arquivo);
      }
    }
    if (tipo !== 0 && !d.url) return erro("Falta o endereço.");
    if (d.url && !/^https?:\/\/[^\s]+$/i.test(d.url)) return erro("O endereço precisa começar com http:// ou https://");
    if (tipo === 1 && (!d.usuario || !d.senha)) return erro("Faltam o usuário e a senha.");
    if (tipo === 2 && !/^([0-9A-F]{2}:){5}[0-9A-F]{2}$/.test(d.mac)) return erro("O MAC precisa ter este formato: 00:1A:79:00:00:00");
    const dados = await cifrar(env, txt.encode(JSON.stringify(d)));
    if (antiga) {
      await bd.prepare("UPDATE lista SET nome=?,tipo=?,dados=?,arquivo=?,versao=versao+1,mudou=? WHERE id=?").bind(nome, tipo, dados, arquivo, Date.now(), antiga.id).run();
      await bd.prepare("UPDATE aparelho SET estado=NULL WHERE lista=?").bind(antiga.id).run();
    }
    const novo = antiga ? null : await bd.prepare("INSERT INTO lista(nome,tipo,dados,arquivo,mudou) VALUES(?,?,?,?,?)").bind(nome, tipo, dados, arquivo, Date.now()).run();
    return json({ ok: true, id: antiga ? antiga.id : novo.meta.last_row_id });
  }
  if (r && r[1] && m === "DELETE") {
    await bd.batch([bd.prepare("UPDATE aparelho SET lista=NULL, estado=NULL WHERE lista=?").bind(Number(r[1])), bd.prepare("DELETE FROM lista WHERE id=?").bind(Number(r[1]))]);
    return json({ ok: true });
  }
  return erro("Não encontrado.", 404);
}

// ---------------------------------------------------------------- rotas usadas pelas TVs

async function tv(req, env, url) {
  const bd = env.BD, agora = Date.now();
  if (url.pathname === "/tv/registrar" && req.method === "POST") {
    const ip = req.headers.get("cf-connecting-ip") || "local";
    if (await passou(env, "tv:" + ip, 20, 60 * MIN)) return erro("Muitos códigos pedidos. Espere um pouco.", 429);
    const b = await req.json();
    if (!/^[0-9a-f]{32}$/.test(b.id) || !/^[0-9a-f]{64}$/.test(b.segredo)) return erro("Pedido inválido.");
    await bd.prepare("DELETE FROM aparelho WHERE codigo IS NOT NULL AND (expira<? OR id=?)").bind(agora, b.id).run();
    const { n } = await bd.prepare("SELECT COUNT(*) n FROM aparelho WHERE codigo IS NOT NULL").first();
    if (n >= 60) return erro("Há TVs demais esperando no painel.", 429);
    const codigo = [...crypto.getRandomValues(new Uint8Array(8))].map((x) => ALFABETO[x % ALFABETO.length]).join("");
    const r = await bd.prepare("INSERT OR IGNORE INTO aparelho(id,segredo,modelo,codigo,expira,visto) VALUES(?,?,?,?,?,?)")
      .bind(b.id, await sha(b.segredo), String(b.modelo || "").slice(0, 60), codigo, agora + 15 * MIN, agora).run();
    return r.meta.changes ? json({ codigo: codigo.slice(0, 4) + "-" + codigo.slice(4), minutos: 15 }) : erro("Tente de novo.", 409);
  }

  const a = /^Bearer ([0-9a-f]{32})\.([0-9a-f]{64})$/.exec(req.headers.get("authorization") || "");
  const ap = a && (await bd.prepare("SELECT * FROM aparelho WHERE id=?").bind(a[1]).first());
  if (!ap || !(await igual(env, ap.segredo, await sha(a[2])))) return erro("Aparelho não ligado.", 401);
  const bloqueada = (ap.codigo || "").startsWith("X:");
  if (ap.codigo && ap.expira <= agora) return erro("Código vencido.", 401);
  if (bloqueada) return json({ ligado: false });

  // O que a TV conta sobre ela mesma
  const cab = (n) => { try { return decodeURIComponent(req.headers.get(n) || ""); } catch { return ""; } };
  if (url.pathname === "/tv/lista" && req.headers.has("x-info")) {
    let d = {};
    try { for (const [k, v] of Object.entries(JSON.parse(cab("x-info"))).slice(0, 32)) d[k.slice(0, 12)] = typeof v === "string" ? v.slice(0, 120) : typeof v === "number" || typeof v === "boolean" ? v : null; } catch {}
    const novo = JSON.stringify(d);
    const { dados } = (await bd.prepare("SELECT dados FROM info WHERE id=?").bind(ap.id).first()) || {};
    if (dados !== novo) await bd.prepare("INSERT INTO info(id,dados) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET dados=excluded.dados").bind(ap.id, novo).run();
  }
  if (ap.codigo) {
    // Ainda não aprovada: continua esperando enquanto o app for aberto
    if (agora - (ap.visto || 0) > 50_000) await bd.prepare("UPDATE aparelho SET visto=?, app=?, expira=? WHERE id=?").bind(agora, (req.headers.get("x-app") || "").slice(0, 20), url.searchParams.has("l") ? agora + 30 * DIA : ap.expira, ap.id).run();
    return json({ ligado: false, codigo: ap.codigo.slice(0, 4) + "-" + ap.codigo.slice(4) });
  }
  const ct = (await bd.prepare("SELECT * FROM controle WHERE id=?").bind(ap.id).first()) || {};
  const extras = JSON.parse(ct.extras || "[]").filter((x) => x !== ap.lista);
  const listaPor = (id) => bd.prepare("SELECT * FROM lista WHERE id=?").bind(id).first();
  const l = ap.lista && (await listaPor(ap.lista));

  if (url.pathname === "/tv/m3u" && req.method === "GET") {
    const q = Number(url.searchParams.get("l")) || ap.lista;
    const x = q === ap.lista ? l : extras.includes(q) ? await listaPor(q) : null;
    if (!x || !x.arquivo) return erro("Sem arquivo.", 404);
    return new Response(await decifrar(env, x.arquivo), { headers: { "content-type": "audio/x-mpegurl; charset=utf-8", "cache-control": "no-store" } });
  }
  if (url.pathname === "/tv/lista" && req.method === "GET") {
    const versao = l ? `${l.id}.${l.versao}` : "";
    // "versao|resultado": um resultado de lista antiga não vale para a nova
    let estado = null;
    { const [v, t] = cab("x-estado").split("|"); if (versao && v === versao) estado = (t || "").slice(0, 200) || null; }
    const app = (req.headers.get("x-app") || "").slice(0, 20);
    // Com o app fechado a TV também busca a lista, mas isso não quer dizer que alguém esteja assistindo
    const fundo = req.headers.has("x-fundo");
    if ((!fundo && agora - (ap.visto || 0) > 50_000) || app !== ap.app || (estado && estado !== ap.estado))
      await bd.prepare("UPDATE aparelho SET visto=?, app=?, estado=COALESCE(?,estado) WHERE id=?").bind(fundo ? ap.visto : agora, app, estado, ap.id).run();
    if (req.headers.has("x-canal")) {
      const t = cab("x-canal"), sinal = t[0] === "0" ? 0 : 1, canal = t.slice(1, 81);
      const s = await bd.prepare("SELECT canal,sinal FROM situacao WHERE id=?").bind(ap.id).first();
      if (!s || s.canal !== canal || s.sinal !== sinal)
        await bd.prepare("INSERT INTO situacao(id,canal,sinal) VALUES(?,?,?) ON CONFLICT(id) DO UPDATE SET canal=excluded.canal, sinal=excluded.sinal").bind(ap.id, canal, sinal).run();
    }
    const fonte = async (x) => {
      const d = await abrir(env, x.dados);
      return { nome: x.nome, tipo: x.tipo, url: x.arquivo ? url.origin + "/tv/m3u" + (x.id === ap.lista ? "" : "?l=" + x.id) : d.url, usuario: d.usuario || "", senha: d.senha || "", mac: d.mac || "" };
    };
    const r = { ligado: true, nome: ap.nome, versao };
    if (!url.searchParams.has("l")) {
      // Aplicativos até a versão 1.4
      if (l && url.searchParams.get("v") !== versao) r.fonte = await fonte(l);
      return json(r);
    }
    const tem = new Set(url.searchParams.get("l").split(","));
    r.listas = [];
    for (const x of [l, ...(await Promise.all(extras.map(listaPor)))]) {
      if (!x) continue;
      const v = `${x.id}.${x.versao}`;
      r.listas.push({ versao: v, ...(tem.has(v) ? {} : { fonte: await fonte(x) }) });
    }
    if (ct.ajustes) r.ajustes = { n: ct.ajustesN, ...JSON.parse(ct.ajustes) };
    if (ct.ordem) {
      const o = JSON.parse(ct.ordem);
      // Trocar de canal só vale na hora; as outras esperam a TV ligar
      if (agora - o.quando < (o.tipo === "canal" ? 3 * MIN : 7 * DIA)) r.ordem = { n: ct.ordemN, tipo: o.tipo, valor: o.valor };
    }
    return json(r);
  }
  return erro("Não encontrado.", 404);
}
