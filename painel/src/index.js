// Painel privado do Órion. Segredos no Cloudflare: SENHA (sua senha) e CHAVE (cifra as listas).
import { PAGINA } from "./pagina.js";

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
    return json({ listas, aparelhos, agora: Date.now() });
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

  let r = /^\/api\/aparelho\/([0-9a-f]{32})$/.exec(c);
  if (r && m === "PUT") {
    const b = await req.json();
    const nome = String(b.nome || "").trim().slice(0, 40);
    if (!nome) return erro("Dê um nome ao aparelho.");
    await bd.prepare("UPDATE aparelho SET nome=?, lista=?, estado=CASE WHEN lista IS ? THEN estado ELSE NULL END WHERE id=? AND codigo IS NULL")
      .bind(nome, Number(b.lista) || null, Number(b.lista) || null, r[1]).run();
    return json({ ok: true });
  }
  if (r && m === "DELETE") {
    await bd.batch([bd.prepare("DELETE FROM aparelho WHERE id=?").bind(r[1]), bd.prepare("DELETE FROM situacao WHERE id=?").bind(r[1])]);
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
    const tipo = Number(b.tipo), nome = s("nome", 40);
    const mesmo = antiga && antiga.tipo === tipo;
    const d = { url: s("url", 2000), usuario: s("usuario", 200), senha: s("senha", 200), mac: s("mac", 17).toUpperCase() };
    if (![0, 1, 2].includes(tipo)) return erro("Tipo inválido.");
    if (!nome) return erro("Dê um nome à lista.");
    // Campos secretos em branco mantêm o que já estava salvo
    if (mesmo && !d.senha) d.senha = antes.senha;
    let arquivo = null;
    if (tipo === 0) {
      if (typeof b.arquivo === "string" && b.arquivo) {
        const bytes = txt.encode(b.arquivo);
        if (bytes.length > LIMITE_ARQUIVO) return erro("Arquivo grande demais (máximo 1,5 MB). Use o link da lista.");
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
    } else await bd.prepare("INSERT INTO lista(nome,tipo,dados,arquivo,mudou) VALUES(?,?,?,?,?)").bind(nome, tipo, dados, arquivo, Date.now()).run();
    return json({ ok: true });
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
    const codigo = [...crypto.getRandomValues(new Uint8Array(8))].map((x) => ALFABETO[x % ALFABETO.length]).join("");
    const r = await bd.prepare("INSERT OR IGNORE INTO aparelho(id,segredo,modelo,codigo,expira) VALUES(?,?,?,?,?)")
      .bind(b.id, await sha(b.segredo), String(b.modelo || "").slice(0, 60), codigo, agora + 15 * MIN).run();
    return r.meta.changes ? json({ codigo: codigo.slice(0, 4) + "-" + codigo.slice(4), minutos: 15 }) : erro("Tente de novo.", 409);
  }

  const a = /^Bearer ([0-9a-f]{32})\.([0-9a-f]{64})$/.exec(req.headers.get("authorization") || "");
  const ap = a && (await bd.prepare("SELECT * FROM aparelho WHERE id=?").bind(a[1]).first());
  if (!ap || !(await igual(env, ap.segredo, await sha(a[2])))) return erro("Aparelho não ligado.", 401);
  if (ap.codigo) return ap.expira > agora ? json({ ligado: false }) : erro("Código vencido.", 401);
  const l = ap.lista && (await bd.prepare("SELECT * FROM lista WHERE id=?").bind(ap.lista).first());

  if (url.pathname === "/tv/m3u" && req.method === "GET") {
    if (!l || !l.arquivo) return erro("Sem arquivo.", 404);
    return new Response(await decifrar(env, l.arquivo), { headers: { "content-type": "audio/x-mpegurl; charset=utf-8", "cache-control": "no-store" } });
  }
  if (url.pathname === "/tv/lista" && req.method === "GET") {
    const versao = l ? `${l.id}.${l.versao}` : "";
    // "versao|resultado": um resultado de lista antiga não vale para a nova
    let estado = null;
    try { const [v, t] = decodeURIComponent(req.headers.get("x-estado") || "").split("|"); if (versao && v === versao) estado = (t || "").slice(0, 200) || null; } catch {}
    await bd.prepare("UPDATE aparelho SET visto=?, app=?, estado=COALESCE(?,estado) WHERE id=?")
      .bind(agora, (req.headers.get("x-app") || "").slice(0, 20), estado, ap.id).run();
    const situ = req.headers.get("x-canal");
    if (situ !== null) {
      let canal = "", sinal = 1;
      try { const t = decodeURIComponent(situ); sinal = t[0] === "0" ? 0 : 1; canal = t.slice(1, 81); } catch {}
      await bd.prepare("INSERT INTO situacao(id,canal,sinal) VALUES(?,?,?) ON CONFLICT(id) DO UPDATE SET canal=excluded.canal, sinal=excluded.sinal").bind(ap.id, canal, sinal).run();
    }
    const r = { ligado: true, nome: ap.nome, versao };
    if (l && url.searchParams.get("v") !== versao) {
      const d = await abrir(env, l.dados);
      r.fonte = { nome: l.nome, tipo: l.tipo, url: l.arquivo ? url.origin + "/tv/m3u" : d.url, usuario: d.usuario || "", senha: d.senha || "", mac: d.mac || "" };
    }
    return json(r);
  }
  return erro("Não encontrado.", 404);
}
