import AppKit
import Combine
import SwiftUI

enum Filtro: Hashable { case todos, favoritos, categoria(String) }

/** Listas, canais e escolhas da pessoa. */
@MainActor
final class Loja: ObservableObject {
    @Published var fontes: [Fonte] = Disco.ler([Fonte].self, "fontes.json") ?? []
    @Published private(set) var ativa: UUID?
    @Published private(set) var itens: [Item] = []
    @Published private(set) var visiveis: [Item] = []
    @Published private(set) var categorias: [(nome: String, total: Int)] = []
    @Published var tipo = TipoItem.canal { didSet { if tipo != oldValue { filtro = .todos; serie = nil; recontar() } } }
    @Published var filtro = Filtro.todos { didSet { if filtro != oldValue { serie = nil; filtrar() } } }
    @Published var busca = "" { didSet { if busca != oldValue { filtrar(espera: 0.25) } } }
    @Published private(set) var favoritos = Set(UserDefaults.standard.stringArray(forKey: "favoritos") ?? [])
    @Published private(set) var marcas = UserDefaults.standard.dictionary(forKey: "adultos") as? [String: Bool] ?? [:]
    @Published var mostrarAdultos = UserDefaults.standard.bool(forKey: "mostrarAdultos") { didSet { UserDefaults.standard.set(mostrarAdultos, forKey: "mostrarAdultos"); recontar() } }
    @Published private(set) var serie: (item: Item, eps: [Item])?
    @Published var recado: String?
    @Published private(set) var carregando = false
    @Published private(set) var painel = Painel.Situacao()
    @Published var novaVersao: VersaoMac?

    let tocador = Tocador()
    /** Canais percorridos pelas setas. */
    private(set) var fila: [Item] = []
    private var filtrando = 0
    private var ligacoes = Set<AnyCancellable>()
    private var relogio: Timer?

    var fonte: Fonte? { fontes.first { $0.id == ativa } }

    init() {
        tocador.objectWillChange.sink { [weak self] _ in self?.objectWillChange.send() }.store(in: &ligacoes)
        let g = UserDefaults.standard.string(forKey: "ativa").flatMap(UUID.init)
        ativa = fontes.first { $0.id == g }?.id ?? fontes.first?.id
        if let f = fonte {
            Task {
                await carregar(f, tocar: true)
                // Lista com mais de 12 horas: atualiza depois que o canal já abriu
                let q = UserDefaults.standard.object(forKey: "atualizada." + f.id.uuidString) as? Date ?? .distantPast
                if Date().timeIntervalSince(q) > 12 * 3600 { try? await Task.sleep(nanoseconds: 60_000_000_000); try? await atualizar(f) }
            }
        }
        if Painel.disponivel {
            Task { try? await Task.sleep(nanoseconds: 2_000_000_000); await sincronizar() }
            relogio = Timer.scheduledTimer(withTimeInterval: 30, repeats: true) { [weak self] _ in Task { @MainActor in await self?.sincronizar() } }
        }
    }

    // MARK: listas

    private func arquivo(_ f: Fonte) -> String { "lista-\(f.id.uuidString).json" }
    private func gravarFontes() { Disco.gravar(fontes, "fontes.json"); UserDefaults.standard.set(ativa?.uuidString, forKey: "ativa") }

    private func carregar(_ f: Fonte, tocar: Bool) async {
        carregando = true
        let n = arquivo(f)
        let l = await Task.detached(priority: .userInitiated) { Disco.ler([Item].self, n) ?? [] }.value
        guard f.id == ativa else { return }
        itens = l
        carregando = false
        recontar()
        if tocar { tocarUltimo() }
        if l.isEmpty { do { try await atualizar(f); if tocar { tocarUltimo() } } catch { recado = error.localizedDescription } }
    }

    private func guardar(_ f: Fonte, _ l: [Item]) {
        if let i = fontes.firstIndex(where: { $0.id == f.id }) { fontes[i] = f } else { fontes.append(f) }
        let n = arquivo(f)
        Task.detached(priority: .utility) { Disco.gravar(l, n) }
        UserDefaults.standard.set(Date(), forKey: "atualizada." + f.id.uuidString)
        if ativa == f.id { itens = l; recontar() }
        gravarFontes()
    }

    func atualizar(_ f: Fonte) async throws { guardar(f, try await Catalogo.unico.importar(f)) }

    /** Só grava se a lista realmente abrir. */
    func salvar(_ f: Fonte) async throws {
        var f = f
        if f.nome.trimmingCharacters(in: .whitespaces).isEmpty { f.nome = "Minha lista" }
        f.mac = f.mac.uppercased()
        if f.url.isEmpty { throw Aviso("Falta o endereço.") }
        if f.tipo == .xtream, f.usuario.isEmpty || f.senha.isEmpty { throw Aviso("Faltam o usuário e a senha.") }
        if f.tipo == .portal, !Portal.macValido(f.mac) { throw Aviso("O MAC precisa ter este formato: 00:1A:79:00:00:00") }
        let l = try await Catalogo.unico.importar(f)
        guardar(f, l)
        usar(f, l)
    }

    /** [lista] já baixada: usa direto, sem depender da gravação em disco, que ainda pode estar no meio. */
    func usar(_ f: Fonte, _ lista: [Item]? = nil) {
        ativa = f.id
        filtro = .todos; busca = ""; serie = nil
        gravarFontes()
        tocador.parar()
        if let l = lista { itens = l; carregando = false; recontar(); tocarUltimo() } else { Task { await carregar(f, tocar: true) } }
    }

    func apagar(_ f: Fonte) {
        fontes.removeAll { $0.id == f.id }
        Disco.apagar(arquivo(f))
        if ativa == f.id {
            tocador.parar(); itens = []; ativa = fontes.first?.id; recontar()
            if let n = fonte { usar(n) }
        }
        gravarFontes()
    }

    // MARK: filtros

    func adulto(_ i: Item) -> Bool { marcas[i.chave] ?? i.adulto }

    private func recontar() {
        var ordem: [String] = [], n: [String: Int] = [:]
        for i in itens where i.tipo == tipo && (mostrarAdultos || !adulto(i)) {
            if n[i.categoria] == nil { ordem.append(i.categoria) }
            n[i.categoria, default: 0] += 1
        }
        categorias = ordem.map { ($0, n[$0]!) }
        filtrar()
    }

    private func filtrar(espera: Double = 0) {
        filtrando += 1
        let n = filtrando, l = itens, t = tipo, f = filtro, q = Texto.simples(busca.trimmingCharacters(in: .whitespaces)), fav = favoritos, m = marcas, ad = mostrarAdultos
        Task {
            if espera > 0 { try? await Task.sleep(nanoseconds: UInt64(espera * 1e9)); if n != filtrando { return } }
            let r = await Task.detached(priority: .userInitiated) {
                l.filter { i in
                    guard i.tipo == t, ad || !(m[i.chave] ?? i.adulto) else { return false }
                    if !q.isEmpty { return Texto.simples(i.nome).contains(q) }
                    switch f {
                    case .todos: return true
                    case .favoritos: return fav.contains(i.chave)
                    case .categoria(let c): return i.categoria == c
                    }
                }
            }.value
            if n == filtrando { visiveis = r }
        }
    }

    func alternarFavorito(_ i: Item) {
        if favoritos.contains(i.chave) { favoritos.remove(i.chave) } else { favoritos.insert(i.chave) }
        UserDefaults.standard.set(Array(favoritos), forKey: "favoritos")
        if filtro == .favoritos { filtrar() }
    }

    /** Digitou a senha: vale até fechar o app. */
    private var liberado = false
    private var senha: String { UserDefaults.standard.string(forKey: "senhaAdultos") ?? "0000" }

    private func perguntar(_ titulo: String, _ frase: String) -> String? {
        let a = NSAlert(), c = NSSecureTextField(frame: NSRect(x: 0, y: 0, width: 220, height: 24))
        a.messageText = titulo; a.informativeText = frase; a.accessoryView = c
        a.addButton(withTitle: "OK"); a.addButton(withTitle: "Cancelar")
        a.window.initialFirstResponder = c
        return a.runModal() == .alertFirstButtonReturn ? c.stringValue : nil
    }

    private func comSenha(sempre: Bool = false) -> Bool {
        if liberado && !sempre { return true }
        var frase = "Digite a senha de 4 números."
        while let s = perguntar("Conteúdo adulto", frase) {
            if s == senha { liberado = true; return true }
            frase = "Senha errada. Tente de novo."
        }
        return false
    }

    func trocarSenha() {
        guard comSenha(sempre: true) else { return }
        guard let n = perguntar("Senha nova", "Digite 4 números.") else { return }
        guard n.count == 4, n.allSatisfy({ ("0"..."9").contains($0) }) else { recado = "A senha precisa ter 4 números. Nada mudou."; return }
        guard let r = perguntar("Senha nova", "Digite de novo para confirmar.") else { return }
        if r == n { UserDefaults.standard.set(n, forKey: "senhaAdultos"); recado = "Senha trocada." } else { recado = "As duas ficaram diferentes. Nada mudou." }
    }

    func exibirAdultos(_ v: Bool) {
        if v { if comSenha(sempre: true) { mostrarAdultos = true }; return }
        mostrarAdultos = false
        liberado = false
        fila = fila.filter { !adulto($0) }
        if let a = tocador.atual, adulto(a) { tocador.parar(); tocarUltimo() }
    }

    func alternarAdulto(_ i: Item) {
        if adulto(i), !comSenha() { return }
        marcas[i.chave] = !adulto(i)
        UserDefaults.standard.set(marcas, forKey: "adultos")
        recontar()
    }

    // MARK: tocar

    /** Abre no último canal, nunca em um adulto. */
    private func tocarUltimo() {
        guard let f = fonte, tocador.atual == nil else { return }
        let c = itens.filter { $0.tipo == .canal && !adulto($0) }
        let u = UserDefaults.standard.string(forKey: "ultimo." + f.id.uuidString)
        if let i = c.first(where: { $0.chave == u }) ?? c.first { fila = c; tocador.tocar(i, f) }
    }

    func abrir(_ i: Item) {
        guard let f = fonte else { return }
        if adulto(i), !comSenha() { return }
        if i.tipo == .serie, i.chave.hasPrefix("series:") {
            carregando = true
            Task {
                do { serie = (i, try await Xtream(f: f).episodios(i)) } catch { recado = error.localizedDescription }
                carregando = false
            }
            return
        }
        fila = serie?.eps ?? visiveis
        tocar(i, 0)
    }

    func fecharSerie() { serie = nil }

    private func tocar(_ i: Item, _ espera: Double) {
        guard let f = fonte else { return }
        tocador.tocar(i, f, espera: espera)
        if i.tipo == .canal, !adulto(i) { UserDefaults.standard.set(i.chave, forKey: "ultimo." + f.id.uuidString) }
    }

    var posicaoNaFila: Int? { tocador.atual.flatMap { a in fila.firstIndex { $0.chave == a.chave } } }

    func andar(_ passo: Int) {
        guard !fila.isEmpty else { return }
        var p = posicaoNaFila ?? 0
        // Sem a senha, as setas passam por cima dos adultos
        for _ in fila.indices {
            p = ((p + passo) % fila.count + fila.count) % fila.count
            if liberado || !adulto(fila[p]) { tocar(fila[p], 0.3); return }
        }
    }

    // MARK: painel

    private var sincronizando = false
    func sincronizar() async {
        if sincronizando { return }
        sincronizando = true
        defer { sincronizando = false }
        let t = tocador
        let canal = t.atual.map { (t.comSinal ? "1" : "0") + (adulto($0) ? "Canal adulto" : $0.nome) } ?? ""
        let s = NSScreen.main?.frame.size ?? .zero, e = NSScreen.main?.backingScaleFactor ?? 1
        var info: [String: Any] = [
            "nome": Host.current().localizedName ?? "Mac", "android": "macOS " + ProcessInfo.processInfo.operatingSystemVersion.texto,
            "tela": "\(Int(s.width * e)) × \(Int(s.height * e))", "lista": fonte?.nome ?? "", "canais": itens.lazy.filter { $0.tipo == .canal }.count, "auto": true,
        ]
        if t.atual != nil {
            info["video"] = t.detalhes; info["vel"] = t.velocidade; info["trav"] = t.travadas; info["desde"] = Int(t.desde.timeIntervalSince1970 * 1000)
            info["num"] = (posicaoNaFila ?? -1) + 1
        }
        guard let n = try? await Painel.unico.sincronizar(atuais: fontes.filter { $0.painel != nil }, canal: canal, info: info) else { return }
        painel = n.situacao
        for (f, l) in n.fontes { guardar(f, l) }
        if !n.pedidas.isEmpty {
            for f in fontes { if let p = f.painel?.components(separatedBy: ".")[0], !n.pedidas.contains(p), f.id != ativa || fontes.contains(where: { $0.painel?.hasPrefix((n.principal ?? "-") + ".") == true }) { apagar(f) } }
        }
        // Só troca de lista quando o painel muda a principal, para respeitar a escolha feita aqui
        if let p = n.principal, let f = fontes.first(where: { $0.painel?.hasPrefix(p + ".") == true }), p != UserDefaults.standard.string(forKey: "principal") {
            UserDefaults.standard.set(p, forKey: "principal")
            if ativa != f.id { usar(f) } else if t.atual == nil { tocarUltimo() }
        }
        if let o = n.ordem { await cumprir(o.tipo, o.valor) }
    }

    private func cumprir(_ tipo: String, _ valor: String) async {
        var r = ""
        switch tipo {
        case "canal":
            let c = itens.filter { $0.tipo == .canal && !adulto($0) }, q = Texto.simples(valor)
            let i = Int(valor).flatMap { n in c.indices.contains(n - 1) ? c[n - 1] : nil } ?? c.first { Texto.simples($0.nome) == q } ?? c.first { Texto.simples($0.nome).contains(q) }
            if let i { fila = c; tocar(i, 0); r = "Mudou para \(i.nome)" } else { r = "Não achei o canal \(valor)" }
        case "recarregar":
            if let f = fonte { do { try await atualizar(f); r = "\(itens.count) itens recarregados" } catch { r = error.localizedDescription } } else { r = "Este Mac está sem lista" }
        default:
            novaVersao = await Atualizador.procurar()
            r = novaVersao.map { "Versão \($0.nome): esperando confirmarem no Mac" } ?? "Já está na versão mais nova"
        }
        await Painel.unico.responder(r)
    }
}

extension OperatingSystemVersion { var texto: String { "\(majorVersion).\(minorVersion)" } }
