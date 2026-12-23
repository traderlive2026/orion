import Foundation

struct Transmissao {
    var url: URL
    var cabecalhos: [String: String] = [:]
    var reserva: URL?
}

enum Rede {
    static let agente = "Orion/1.0"
    static let sessao: URLSession = {
        let c = URLSessionConfiguration.ephemeral
        c.timeoutIntervalForRequest = 20
        c.timeoutIntervalForResource = 300
        c.httpAdditionalHeaders = ["User-Agent": agente]
        return URLSession(configuration: c)
    }()

    static func endereco(_ t: String) throws -> URL {
        let s = t.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: s.contains("://") ? s : "http://" + s), u.host != nil else { throw Aviso("Endereço inválido.") }
        return u
    }

    static func abrir(_ url: URL, _ cab: [String: String] = [:], corpo: Data? = nil) async throws -> Data {
        var r = URLRequest(url: url)
        cab.forEach { r.setValue($1, forHTTPHeaderField: $0) }
        if let corpo {
            r.httpMethod = "POST"
            r.httpBody = corpo
            r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        do {
            let (d, x) = try await sessao.data(for: r)
            let c = (x as? HTTPURLResponse)?.statusCode ?? 200
            if c == 401 || c == 403 { throw AcessoNegado() }
            if !(200...299).contains(c) { throw Aviso("O servidor respondeu com erro \(c).") }
            return d
        } catch let e as URLError {
            switch e.code {
            case .cannotFindHost, .dnsLookupFailed: throw Aviso("Endereço não encontrado. Confira o servidor e a internet.")
            case .timedOut: throw Aviso("O servidor demorou demais para responder.")
            case .notConnectedToInternet: throw Aviso("O Mac está sem internet.")
            default: throw Aviso("Não consegui conectar ao servidor.")
            }
        }
    }

    static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? ""
    }
}

// MARK: - M3U

enum ListaM3u {
    static func ler(_ d: Data) throws -> [Item] {
        guard let t = String(data: d, encoding: .utf8) ?? String(data: d, encoding: .isoLatin1) else { throw Aviso("Não consegui ler essa lista.") }
        var r: [Item] = []
        var nome = "", grupo = "", logo = "", agente = "", info = false, primeira = true
        // Aceita quebras de linha do Windows e a marca invisível no começo do arquivo
        for bruta in t.split(whereSeparator: \.isNewline) {
            let l = bruta.trimmingCharacters(in: CharacterSet.whitespaces.union(CharacterSet(charactersIn: "\u{FEFF}")))
            if l.isEmpty { continue }
            if primeira {
                primeira = false
                if l.hasPrefix("<") || l.hasPrefix("{") { throw Aviso("Esse endereço não é uma lista M3U.") }
            }
            if l.hasPrefix("#") {
                let u = l.uppercased()
                if u.hasPrefix("#EXTINF") {
                    nome = aposVirgula(l)
                    if nome.isEmpty { nome = atributo(l, "tvg-name") }
                    grupo = atributo(l, "group-title"); logo = atributo(l, "tvg-logo"); agente = ""; info = true
                } else if u.hasPrefix("#EXTGRP:") {
                    if grupo.isEmpty { grupo = String(l.dropFirst(8)).trimmingCharacters(in: .whitespaces) }
                } else if u.hasPrefix("#EXTVLCOPT:HTTP-USER-AGENT=") {
                    agente = String(l.dropFirst(27))
                } else if u.hasPrefix("#EXT-X-") { throw Aviso("Esse endereço é de um único canal, não de uma lista.") }
            } else if info, l.contains("://") {
                let limpo = l.split(separator: "|").first.map { $0.lowercased().split(separator: "?").first.map(String.init) ?? "" } ?? ""
                let filme = ["mp4", "mkv", "avi", "mov", "m4v", "wmv", "flv"].contains { limpo.hasSuffix("." + $0) }
                let tipo: TipoItem = l.contains("/series/") ? .serie : l.contains("/movie/") || filme ? .filme : .canal
                r.append(Item(tipo: tipo, chave: l, nome: nome.isEmpty ? "Sem nome" : nome, categoria: grupo.isEmpty ? "Sem categoria" : grupo,
                              url: !agente.isEmpty && !l.contains("|") ? l + "|User-Agent=" + agente : l, logo: logo))
                info = false
            }
        }
        return r
    }

    private static func atributo(_ l: String, _ n: String) -> String {
        guard let a = l.range(of: n + "=\"", options: .caseInsensitive), let b = l[a.upperBound...].firstIndex(of: "\"") else { return "" }
        return String(l[a.upperBound..<b])
    }

    private static func aposVirgula(_ l: String) -> String {
        var aspas = false
        for i in l.indices {
            if l[i] == "\"" { aspas.toggle() }
            if l[i] == ",", !aspas { return String(l[l.index(after: i)...]).trimmingCharacters(in: .whitespaces) }
        }
        return ""
    }

    static func transmissao(_ url: String) throws -> Transmissao {
        let p = url.split(separator: "|", maxSplits: 1).map(String.init)
        guard let u = URL(string: p.first?.trimmingCharacters(in: .whitespaces) ?? "") else { throw Aviso("Endereço inválido.") }
        var c: [String: String] = [:]
        for kv in (p.count > 1 ? p[1] : "").split(separator: "&") {
            let x = kv.split(separator: "=", maxSplits: 1).map(String.init)
            if x.count == 2 { c[x[0]] = x[1] }
        }
        return Transmissao(url: u, cabecalhos: c)
    }
}

/** Os servidores misturam números, textos e nulos; aqui tudo vira texto. */
extension Dictionary where Key == String, Value == Any {
    func t(_ k: String) -> String {
        switch self[k] {
        case let s as String: return s
        case let n as NSNumber: return n.stringValue
        default: return ""
        }
    }
}

private func json(_ d: Data) -> Any? { try? JSONSerialization.jsonObject(with: d, options: .fragmentsAllowed) }
private func objetos(_ a: Any?) -> [[String: Any]] {
    if let l = a as? [Any] { return l.compactMap { $0 as? [String: Any] } }
    if let o = a as? [String: Any] { return o.values.compactMap { $0 as? [String: Any] } }
    return []
}

// MARK: - Xtream Codes

struct Xtream {
    let f: Fonte
    private var base: String {
        var u = f.url.trimmingCharacters(in: .whitespaces)
        if !u.contains("://") { u = "http://" + u }
        u = u.components(separatedBy: "?")[0]
        for s in ["/player_api.php", "/get.php"] where u.hasSuffix(s) { u.removeLast(s.count) }
        while u.hasSuffix("/") { u.removeLast() }
        return u
    }
    private func api(_ q: String) throws -> URL { try Rede.endereco("\(base)/player_api.php?username=\(Rede.enc(f.usuario))&password=\(Rede.enc(f.senha))\(q)") }

    func importar() async throws -> [Item] {
        guard let u = (json(try await Rede.abrir(api(""))) as? [String: Any])?["user_info"] as? [String: Any] else { throw Aviso("Esse servidor não respondeu como Xtream Codes.") }
        if u.t("auth") != "1" { throw Aviso("Usuário ou senha incorretos.") }
        if u.t("status").lowercased() == "expired" { throw Aviso("O plano dessa conta está vencido.") }
        if ["banned", "disabled"].contains(u.t("status").lowercased()) { throw Aviso("Essa conta está desativada no servidor.") }
        // Filmes e séries são opcionais: sem eles, os canais continuam valendo
        return try await bloco("live", .canal) + ((try? await bloco("vod", .filme)) ?? []) + ((try? await bloco("series", .serie)) ?? [])
    }

    private func bloco(_ n: String, _ tipo: TipoItem) async throws -> [Item] {
        var cats: [String: String] = [:]
        for o in objetos(json(try await Rede.abrir(api("&action=get_\(n)_categories")))) { cats[o.t("category_id")] = o.t("category_name") }
        let acao = tipo == .serie ? "get_series" : "get_\(n)_streams"
        return objetos(json(try await Rede.abrir(api("&action=\(acao)")))).compactMap { o in
            let id = o.t(tipo == .serie ? "series_id" : "stream_id")
            if id.isEmpty { return nil }
            let nome = o.t("name").trimmingCharacters(in: .whitespaces), c = cats[o.t("category_id")] ?? ""
            return Item(tipo: tipo, chave: "\(n):\(id)", nome: nome.isEmpty ? "Sem nome" : nome, categoria: c.isEmpty ? "Sem categoria" : c, url: id,
                        ext: o.t("container_extension"), adulto: o.t("is_adult") == "1", logo: o.t(tipo == .serie ? "cover" : "stream_icon"))
        }
    }

    func episodios(_ s: Item) async throws -> [Item] {
        guard let r = json(try await Rede.abrir(api("&action=get_series_info&series_id=\(s.url)"))) as? [String: Any] else { return [] }
        var temporadas: [(String, [[String: Any]])] = []
        if let o = r["episodes"] as? [String: Any] { temporadas = o.map { ($0.key, objetos($0.value)) }.sorted { (Int($0.0) ?? 0) < (Int($1.0) ?? 0) } }
        if let l = r["episodes"] as? [Any] { temporadas = l.enumerated().map { ("\($0.offset + 1)", objetos($0.element)) } }
        var n = 0
        return temporadas.flatMap { t, eps in
            eps.map { e in
                n += 1
                let temp = e.t("season").isEmpty ? t : e.t("season")
                return Item(tipo: .serie, chave: "ep:\(e.t("id"))", num: n, nome: "T\(temp) E\(e.t("episode_num"))  \(e.t("title"))", categoria: s.nome, url: e.t("id"),
                            ext: e.t("container_extension").isEmpty ? "mp4" : e.t("container_extension"), adulto: s.adulto, logo: s.logo)
            }
        }
    }

    func transmissao(_ i: Item) throws -> Transmissao {
        let c = "\(Rede.enc(f.usuario))/\(Rede.enc(f.senha))/\(i.url)", e = i.ext.isEmpty ? "mp4" : i.ext
        switch i.tipo {
        // No Mac o HLS vem primeiro: usa o reprodutor da Apple, mais leve
        case .canal: return Transmissao(url: try Rede.endereco("\(base)/live/\(c).m3u8"), reserva: try Rede.endereco("\(base)/live/\(c).ts"))
        case .filme: return Transmissao(url: try Rede.endereco("\(base)/movie/\(c).\(e)"))
        case .serie: return Transmissao(url: try Rede.endereco("\(base)/series/\(c).\(e)"))
        }
    }
}

// MARK: - Portal Stalker / MAC

actor Portal {
    let f: Fonte
    private var api = "", token = ""
    init(_ f: Fonte) { self.f = f }

    static func raiz(_ url: String) -> String {
        var u = url.trimmingCharacters(in: .whitespaces)
        if !u.contains("://") { u = "http://" + u }
        u = u.components(separatedBy: "?")[0]
        while u.hasSuffix("/") { u.removeLast() }
        for s in ["/index.html", "/portal.php", "/server/load.php"] where u.hasSuffix(s) { u.removeLast(s.count) }
        if u.hasSuffix("/c") { u.removeLast(2) }
        return u
    }
    static func macValido(_ m: String) -> Bool { m.range(of: #"^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$"#, options: .regularExpression) != nil }
    private static let agente = "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"

    private func js(_ q: String) async throws -> Any? {
        var c = ["User-Agent": Self.agente, "X-User-Agent": "Model: MAG250; Link: WiFi", "Referer": Self.raiz(f.url) + "/c/",
                 "Cookie": "mac=\(Rede.enc(f.mac.uppercased())); stb_lang=en; timezone=America%2FSao_Paulo"]
        if !token.isEmpty { c["Authorization"] = "Bearer " + token }
        return (json(try await Rede.abrir(Rede.endereco("\(api)?\(q)&JsHttpRequest=1-xml"), c)) as? [String: Any])?["js"]
    }

    func conectar() async throws {
        for c in ["/portal.php", "/server/load.php", "/stalker_portal/server/load.php"] {
            api = Self.raiz(f.url) + c; token = ""
            if let t = ((try? await js("type=stb&action=handshake&token=")) as? [String: Any])?.t("token"), !t.isEmpty {
                token = t
                _ = try? await js("type=stb&action=get_profile&hd=1&auth_second_step=0")
                return
            }
        }
        throw Aviso("O portal não respondeu. Confira o endereço e se o MAC está cadastrado.")
    }

    func importar() async throws -> [Item] {
        try await conectar()
        var cats: [String: String] = [:]
        for o in objetos(try await js("type=itv&action=get_genres")) { cats[o.t("id")] = o.t("title") }
        return objetos((try await js("type=itv&action=get_all_channels") as? [String: Any])?["data"]).map { o in
            let l = o.t("logo")
            return Item(chave: "itv:" + o.t("id"), nome: o.t("name").isEmpty ? "Sem nome" : o.t("name"), categoria: cats[o.t("tv_genre_id")] ?? "Sem categoria",
                        url: o.t("cmd"), adulto: o.t("censored") == "1", logo: l.contains("://") ? l : "")
        }
    }

    func transmissao(_ i: Item) async throws -> Transmissao {
        if token.isEmpty { try await conectar() }
        func link() async throws -> String { (try await js("type=itv&action=create_link&cmd=\(Rede.enc(i.url))&series=0&forced_storage=0&disable_ad=0") as? [String: Any])?.t("cmd") ?? "" }
        var c = (try? await link()) ?? ""
        if c.isEmpty { try await conectar(); c = try await link() }
        let u = String((c.isEmpty ? i.url : c).split(separator: " ").last ?? "")
        guard u.contains("://"), !u.contains("://localhost"), let url = URL(string: u) else { throw Aviso("O portal não liberou esse canal.") }
        return Transmissao(url: url, cabecalhos: ["User-Agent": Self.agente])
    }
}

// MARK: - Ponto único

actor Catalogo {
    static let unico = Catalogo()
    private var portais: [Fonte: Portal] = [:]

    func importar(_ f: Fonte) async throws -> [Item] {
        var l: [Item]
        switch f.tipo {
        case .m3u: l = try ListaM3u.ler(try await Rede.abrir(Rede.endereco(f.url), Painel.credencial(f.url)))
        case .xtream: l = try await Xtream(f: f).importar()
        case .portal: l = try await Portal(f).importar()
        }
        if l.isEmpty { throw Aviso("A lista veio vazia. Confira os dados.") }
        var n = [0, 0, 0]
        var cats: [String: Bool] = [:]
        for i in l.indices {
            n[l[i].tipo.rawValue] += 1
            l[i].num = n[l[i].tipo.rawValue]
            let c = l[i].categoria
            let ca = cats[c] ?? Texto.adulto(c)
            cats[c] = ca
            l[i].adulto = l[i].adulto || ca || Texto.adulto(l[i].nome)
            l[i].nome = Texto.limpar(l[i].nome)
        }
        return l
    }

    func transmissao(_ i: Item, _ f: Fonte) async throws -> Transmissao {
        switch f.tipo {
        case .m3u: return try ListaM3u.transmissao(i.url)
        case .xtream: return try Xtream(f: f).transmissao(i)
        case .portal:
            let p = portais[f] ?? Portal(f)
            portais[f] = p
            return try await p.transmissao(i)
        }
    }
}
