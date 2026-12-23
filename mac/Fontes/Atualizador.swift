import AppKit
import CryptoKit

struct VersaoMac: Codable, Equatable {
    var codigo: Int
    var nome: String
    var zip: String
    var sha256: String
    var novidades: String
}

enum Atualizador {
    static let endereco = "https://raw.githubusercontent.com/traderlive2026/orion/main/dist/versao-mac.json"
    static var atual: Int { Int(Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0 }

    static func procurar() async -> VersaoMac? {
        guard let u = URL(string: endereco), let d = try? await Rede.abrir(u), let v = try? JSONDecoder().decode(VersaoMac.self, from: d), v.codigo > atual else { return nil }
        return v
    }

    /** Baixa, confere, troca o app e abre de novo. */
    static func instalar(_ v: VersaoMac) async throws {
        let app = Bundle.main.bundleURL, fm = FileManager.default
        guard fm.isWritableFile(atPath: app.deletingLastPathComponent().path), !app.path.contains("/AppTranslocation/") else {
            throw Aviso("Arraste o Órion para a pasta Aplicativos e tente de novo.")
        }
        guard let u = URL(string: v.zip) else { throw Aviso("Endereço da atualização inválido.") }
        let d = try await Rede.abrir(u)
        guard SHA256.hash(data: d).map({ String(format: "%02x", $0) }).joined() == v.sha256.lowercased() else { throw Aviso("O arquivo da atualização veio incompleto. Tente de novo.") }
        let tmp = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try fm.createDirectory(at: tmp, withIntermediateDirectories: true)
        let z = tmp.appendingPathComponent("o.zip")
        try d.write(to: z)
        try rodar("/usr/bin/ditto", ["-x", "-k", z.path, tmp.path])
        guard let novo = try fm.contentsOfDirectory(at: tmp, includingPropertiesForKeys: nil).first(where: { $0.pathExtension == "app" }) else { throw Aviso("A atualização veio sem o app.") }
        try rodar("/usr/bin/codesign", ["--verify", "--deep", novo.path])
        _ = try fm.replaceItemAt(app, withItemAt: novo)
        try rodar("/bin/sh", ["-c", "(sleep 1; /usr/bin/open -n \"$0\") >/dev/null 2>&1 &", app.path])
        await NSApp.terminate(nil)
    }

    private static func rodar(_ c: String, _ a: [String]) throws {
        let p = Process()
        p.executableURL = URL(fileURLWithPath: c)
        p.arguments = a
        try p.run()
        p.waitUntilExit()
        if p.terminationStatus != 0 { throw Aviso("Não foi possível instalar a atualização.") }
    }
}
