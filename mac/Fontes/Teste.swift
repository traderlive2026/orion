import AppKit

/** Teste automático contra testes/servidor.py: ORION_TESTE=http://localhost:8900 ORION_SAIDA=arquivo */
@MainActor
enum Teste {
    private static var saida = "", falhas = 0
    private static func conta(_ t: String) { saida += t + "\n"; try? saida.write(toFile: ProcessInfo.processInfo.environment["ORION_SAIDA"] ?? "/tmp/teste.txt", atomically: true, encoding: .utf8) }
    private static func ok(_ n: String, _ c: Bool) { conta((c ? "ok    " : "FALHA ") + n); if !c { falhas += 1 } }
    private static func ate(_ s: Double, _ c: () -> Bool) async -> Double? {
        let i = Date()
        while Date().timeIntervalSince(i) < s { if c() { return Date().timeIntervalSince(i) }; try? await Task.sleep(nanoseconds: 50_000_000) }
        return nil
    }

    static func rodar(_ base: String, _ loja: Loja) async {
        let l = try! ListaM3u.ler(Data("\u{FEFF}#EXTM3U\r\n#EXTINF:-1 tvg-logo=\"http://l/a,b.png\" group-title=\"Abertos\",Canal, com vírgula\r\nhttp://x/1.m3u8\r\n#EXTINF:-1,Dois\r\n#EXTGRP:B\r\n#EXTVLCOPT:http-user-agent=T/1\r\nhttp://x/2\r\n#EXTINF:-1,F\r\nhttp://x/f.mp4?a=1\r\n".utf8))
        ok("M3U", l.map(\.nome) == ["Canal, com vírgula", "Dois", "F"] && l[0].logo == "http://l/a,b.png" && l[1].categoria == "B" && l[2].tipo == .filme)
        ok("cabeçalho", (try? ListaM3u.transmissao(l[1].url))?.cabecalhos["User-Agent"] == "T/1")
        ok("página não é lista", (try? ListaM3u.ler(Data("<html>".utf8))) == nil)
        ok("nomes", Texto.limpar("Nova Era TV (1080p) [Not 24/7]") == "Nova Era TV" && Texto.inicial("TV Cultura") == "C")
        ok("adulto", ["Adultos", "XXX", "Filmes +18", "Erótico"].allSatisfy(Texto.adulto) && !["Adult Swim", "Canal 18", "Essex TV"].contains(where: Texto.adulto))
        do {
            try await loja.salvar(Fonte(nome: "Xt", tipo: .xtream, url: base, usuario: "eu", senha: "certa"))
            ok("Xtream: \(loja.itens.map { "\($0.nome) \($0.adulto)" })", loja.itens.map(\.adulto) == [false, true, true, false, false])
            guard let s = loja.itens.last else { throw Aviso("lista vazia") }
            ok("episódios", try await Xtream(f: loja.fonte!).episodios(s).map(\.nome) == ["T1 E1  Piloto", "T2 E1  Volta"])
            do { try await loja.salvar(Fonte(nome: "X", tipo: .xtream, url: base, usuario: "eu", senha: "errada")); ok("senha errada", false) } catch { ok("senha errada", error.localizedDescription == "Usuário ou senha incorretos.") }
            try await loja.salvar(Fonte(nome: "Po", tipo: .portal, url: base + "/c/", mac: "00:1A:79:00:00:01"))
            let t = try await Catalogo.unico.transmissao(loja.itens[0], loja.fonte!)
            ok("Portal", loja.itens.count == 2 && t.url.absoluteString.contains("play_token=z"))
            try await loja.salvar(Fonte(nome: "Canais", tipo: .m3u, url: base + "/canais.m3u"))
        } catch { ok("listas: \(error.localizedDescription)", false) }
        let t = loja.tocador
        for n in ["HLS H264", "HLS H265", "TS H264", "TS H265", "Rede fraca HLS", "Rede falha TS"] {
            guard let i = loja.itens.first(where: { $0.nome == n }) else { ok(n, false); continue }
            loja.abrir(i)
            let a = await ate(30) { t.estado == .tocando && !t.qualidade.isEmpty }
            let seg = n.hasPrefix("Rede") ? 50.0 : 15.0
            var parado = 0.0
            if a != nil { let ini = Date(); while Date().timeIntervalSince(ini) < seg { if t.estado != .tocando { parado += 0.1 }; try? await Task.sleep(nanoseconds: 100_000_000) } }
            ok("\(n): abriu em \(a.map { String(format: "%.1f s", $0) } ?? "nunca"), travadas \(t.travadas), parado \(String(format: "%.1f", parado)) s, \(t.usandoVLC ? "VLC" : "Apple"), \(t.detalhes), \(t.velocidade)", a != nil && t.travadas <= (n.hasPrefix("Rede") ? 4 : 0))
            foto(n)
            if n == "HLS H264" { ok("troca para o VLC não fica presa no H.264", !t.usandoVLC) }
        }
        guard let ne = loja.itens.first(where: { $0.nome == "Nao existe" }) else { conta("\(falhas) FALHAS"); exit(1) }
        loja.abrir(ne)
        ok("canal que não existe avisa", await ate(25) { !t.comSinal } != nil)
        foto("sem sinal")
        loja.abrir(loja.itens[0])
        for _ in 0..<60 { loja.andar(1); try? await Task.sleep(nanoseconds: 40_000_000) }
        for _ in 0..<60 { loja.andar(-1); try? await Task.sleep(nanoseconds: 40_000_000) }
        ok("120 trocas seguidas e volta a tocar", await ate(20) { t.estado == .tocando } != nil && t.atual?.nome == "HLS H264")
        var m = mach_task_basic_info(), c = mach_msg_type_number_t(MemoryLayout<mach_task_basic_info>.size / 4)
        _ = withUnsafeMutablePointer(to: &m) { $0.withMemoryRebound(to: integer_t.self, capacity: Int(c)) { task_info(mach_task_self_, task_flavor_t(MACH_TASK_BASIC_INFO), $0, &c) } }
        conta("memória: \(m.resident_size / 1_048_576) MB")
        conta(falhas == 0 ? "TUDO CERTO" : "\(falhas) FALHAS")
        exit(falhas == 0 ? 0 : 1)
    }

    private static func foto(_ n: String) {
        // O próprio app desenha a janela em um arquivo (o vídeo em si não aparece)
        guard let v = NSApp.windows.first(where: { $0.isVisible })?.contentView?.superview, let r = v.bitmapImageRepForCachingDisplay(in: v.bounds) else { return }
        v.cacheDisplay(in: v.bounds, to: r)
        try? r.representation(using: .png, properties: [:])?.write(to: URL(fileURLWithPath: "/tmp/res/\(n).png"))
    }
}
