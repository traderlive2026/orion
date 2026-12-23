import CryptoKit
import Foundation
import IOKit

/** Conversa com o painel privado no Cloudflare, do mesmo jeito que as TVs: este Mac aparece lá e espera ser aceito. */
actor Painel {
    static let unico = Painel()
    static let base = (Bundle.main.object(forInfoDictionaryKey: "OrionPainel") as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    static var disponivel: Bool { base.hasPrefix("http") && ProcessInfo.processInfo.environment["ORION_PASTA"] == nil }

    struct Situacao: Codable {
        var id = "", segredo = "", codigo = "", nome = "", estado = "", resposta = ""
        var ordemN = 0
        var falhas: [String: Date] = [:]
    }
    struct Novidade {
        var fontes: [(Fonte, [Item])] = []
        var principal: String?
        var pedidas: [String] = []
        var ordem: (tipo: String, valor: String)?
        var situacao = Situacao()
    }

    private var s = Disco.ler(Situacao.self, "painel.json") ?? Situacao()
    private func gravar() { Disco.gravar(s, "painel.json") }

    static func credencial(_ url: String) -> [String: String] {
        guard disponivel, url.components(separatedBy: "?")[0] == base + "/tv/m3u", let s = Disco.ler(Situacao.self, "painel.json") else { return [:] }
        return ["Authorization": "Bearer \(s.id).\(s.segredo)"]
    }

    static func modelo() -> String {
        var n = 0
        sysctlbyname("hw.model", nil, &n, nil, 0)
        var b = [CChar](repeating: 0, count: max(n, 1))
        sysctlbyname("hw.model", &b, &n, nil, 0)
        return "Apple " + String(cString: b)
    }

    func responder(_ t: String) { s.resposta = t; gravar() }

    private func registrar() async throws {
        func novo(_ n: Int) -> String { (0..<n).map { _ in String(format: "%02x", UInt8.random(in: 0...255)) }.joined() }
        let id = novo(16), segredo = novo(32)
        let c = try JSONSerialization.data(withJSONObject: ["id": id, "segredo": segredo, "modelo": Self.modelo()])
        guard let j = try JSONSerialization.jsonObject(with: try await Rede.abrir(Rede.endereco(Self.base + "/tv/registrar"), corpo: c)) as? [String: Any] else { return }
        s = Situacao(id: id, segredo: segredo, codigo: j.t("codigo"))
        gravar()
    }

    private func consultar(_ tem: [String], _ canal: String, _ info: [String: Any]) async throws -> [String: Any] {
        var i = info
        i["resp"] = s.resposta
        let txt = String(data: (try? JSONSerialization.data(withJSONObject: i)) ?? Data(), encoding: .utf8) ?? "{}"
        let v = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        let d = try await Rede.abrir(Rede.endereco(Self.base + "/tv/lista?l=" + Rede.enc(tem.joined(separator: ","))), [
            "Authorization": "Bearer \(s.id).\(s.segredo)", "X-App": v, "X-Canal": Rede.enc(canal), "X-Info": Rede.enc(txt), "X-Estado": Rede.enc(s.estado),
        ])
        let j = (try? JSONSerialization.jsonObject(with: d)) as? [String: Any] ?? [:]
        if j["ligado"] as? Bool == true { s.nome = j.t("nome"); s.codigo = "" } else { s.codigo = j.t("codigo"); s.nome = "" }
        gravar()
        return j
    }

    /** [atuais]: listas que já vieram do painel. */
    func sincronizar(atuais: [Fonte], canal: String, info: [String: Any]) async throws -> Novidade {
        var n = Novidade()
        let tem = atuais.compactMap(\.painel)
        if s.id.isEmpty { try await registrar() }
        var j: [String: Any]
        do { j = try await consultar(tem, canal, info) } catch is AcessoNegado {
            try await registrar()
            j = try await consultar(tem, canal, info)
        }
        n.situacao = s
        guard j["ligado"] as? Bool == true, let l = j["listas"] as? [[String: Any]] else { return n }
        for (k, o) in l.enumerated() {
            let v = o.t("versao"), chave = v.components(separatedBy: ".")[0]
            n.pedidas.append(chave)
            if k == 0 { n.principal = chave }
            guard let d = o["fonte"] as? [String: Any] else {
                if k == 0 { s.estado = v + "|ok" }
                continue
            }
            if let q = s.falhas[v], Date().timeIntervalSince(q) < 3600 { continue }
            var f = atuais.first { $0.painel?.components(separatedBy: ".")[0] == chave } ?? Fonte()
            f.nome = d.t("nome"); f.tipo = TipoFonte(rawValue: Int(d.t("tipo")) ?? 0) ?? .m3u
            f.url = d.t("url"); f.usuario = d.t("usuario"); f.senha = d.t("senha"); f.mac = d.t("mac"); f.painel = v
            do {
                n.fontes.append((f, try await Catalogo.unico.importar(f)))
                s.falhas[v] = nil
                if k == 0 { s.estado = v + "|ok" }
            } catch {
                s.falhas[v] = Date()
                if k == 0 { s.estado = v + "|" + error.localizedDescription }
            }
        }
        if let o = j["ordem"] as? [String: Any], let q = Int(o.t("n")), q != s.ordemN {
            s.ordemN = q
            n.ordem = (o.t("tipo"), o.t("valor"))
        }
        gravar()
        n.situacao = s
        return n
    }
}
