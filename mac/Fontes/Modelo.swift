import Foundation

enum TipoFonte: Int, Codable, CaseIterable, Identifiable {
    case m3u = 0, xtream = 1, portal = 2
    var id: Int { rawValue }
    var nome: String { ["M3U / M3U8", "Xtream Codes", "Portal / MAC"][rawValue] }
}

enum TipoItem: Int, Codable, CaseIterable, Identifiable {
    case canal = 0, filme = 1, serie = 2
    var id: Int { rawValue }
    var nome: String { ["Canais", "Filmes", "Séries"][rawValue] }
}

struct Fonte: Codable, Identifiable, Hashable {
    var id = UUID()
    var nome = ""
    var tipo = TipoFonte.xtream
    var url = ""
    var usuario = ""
    var senha = ""
    var mac = ""
    /** Versão no painel ("12.3"), quando a lista veio de lá. */
    var painel: String?
}

struct Item: Codable, Identifiable, Hashable {
    var tipo = TipoItem.canal
    var chave: String
    var num = 0
    var nome: String
    var categoria = "Sem categoria"
    var url: String
    var ext = ""
    var adulto = false
    var logo = ""
    var id: String { "\(tipo.rawValue)|\(num)|\(chave)" }
}

struct Aviso: LocalizedError {
    let texto: String
    init(_ t: String) { texto = t }
    var errorDescription: String? { texto }
}

/** Resposta 401 ou 403. */
struct AcessoNegado: LocalizedError {
    var errorDescription: String? { "Acesso negado pelo servidor. Confira seus dados ou se o plano está ativo." }
}

enum Texto {
    private static let marcas = try! NSRegularExpression(pattern: #"\s*[(\[](\d{3,4}[pi]|not 24/7|geo-?blocked|offline)[)\]]"#, options: .caseInsensitive)
    private static let palavras = try! NSRegularExpression(
        pattern: #"(\badult(o|os|a|as|s)?\b|\bxxx\b|\+\s?18|\b18\s?\+|porn|er[oó]tic|\bsex(y|o|ual)?\b|\bplayboy\b|\bhentai\b|\bonlyfans\b)"#, options: .caseInsensitive)

    static func limpar(_ n: String) -> String {
        guard n.contains("(") || n.contains("[") else { return n }
        let r = marcas.stringByReplacingMatches(in: n, range: NSRange(n.startIndex..., in: n), withTemplate: "").trimmingCharacters(in: .whitespaces)
        return r.isEmpty ? n : r
    }

    static func adulto(_ t: String) -> Bool {
        let s = t.replacingOccurrences(of: #"adult\s*swim"#, with: "", options: [.regularExpression, .caseInsensitive])
        return palavras.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)) != nil
    }

    static func simples(_ t: String) -> String { t.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "pt_BR")) }

    /** "TV Cultura" vira C, e não T. */
    static func inicial(_ nome: String) -> String {
        let p = nome.split(separator: " ").filter { $0.contains { $0.isLetter || $0.isNumber } }
        let w = p.first { !["tv", "canal", "rede", "a", "o", "radio", "rádio"].contains($0.lowercased()) } ?? p.first
        return w?.first { $0.isLetter || $0.isNumber }.map { String($0).uppercased() } ?? "?"
    }

    static func velocidade(_ bps: Double) -> String {
        bps >= 1_000_000 ? String(format: "%.1f Mb/s", locale: Locale(identifier: "pt_BR"), bps / 1_000_000) : "\(Int(bps / 1000)) kb/s"
    }

    static func qualidade(_ w: Int, _ h: Int) -> String {
        if w >= 3200 || h >= 2000 { return "4K" }
        if w >= 1800 || h >= 1000 { return "Full HD" }
        if w >= 1200 || h >= 700 { return "HD" }
        return "SD"
    }
}

/** Arquivos do app em Application Support, visíveis só para o dono. */
enum Disco {
    static let pasta: URL = {
        let base = ProcessInfo.processInfo.environment["ORION_PASTA"].map { URL(fileURLWithPath: $0) }
            ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Orion")
        try? FileManager.default.createDirectory(at: base, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
        return base
    }()

    static func ler<T: Decodable>(_ t: T.Type, _ nome: String) -> T? {
        (try? Data(contentsOf: pasta.appendingPathComponent(nome))).flatMap { try? JSONDecoder().decode(t, from: $0) }
    }

    static func gravar<T: Encodable>(_ v: T, _ nome: String) {
        let u = pasta.appendingPathComponent(nome)
        guard let d = try? JSONEncoder().encode(v) else { return }
        try? d.write(to: u, options: .atomic)
        try? FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: u.path)
    }

    static func apagar(_ nome: String) { try? FileManager.default.removeItem(at: pasta.appendingPathComponent(nome)) }
}
