import SwiftUI

// MARK: - Logos

@MainActor
final class Logos {
    static let unico = Logos()
    private let memoria: NSCache<NSString, NSImage> = { let c = NSCache<NSString, NSImage>(); c.countLimit = 400; return c }()
    private var ruins = Set<String>()
    private let sessao: URLSession = {
        let c = URLSessionConfiguration.default
        c.urlCache = URLCache(memoryCapacity: 2_000_000, diskCapacity: 60_000_000, directory: Disco.pasta.appendingPathComponent("logos"))
        c.requestCachePolicy = .returnCacheDataElseLoad
        c.timeoutIntervalForRequest = 10
        c.httpMaximumConnectionsPerHost = 4
        return URLSession(configuration: c)
    }()

    func pronta(_ u: String) -> NSImage? { memoria.object(forKey: u as NSString) }

    func buscar(_ u: String) async -> NSImage? {
        if let i = pronta(u) { return i }
        guard !ruins.contains(u), u.hasPrefix("http"), let url = URL(string: u) else { return nil }
        guard let (d, _) = try? await sessao.data(from: url) else { if !Task.isCancelled { ruins.insert(u) }; return nil }
        let img = await Task.detached(priority: .utility) { () -> CGImage? in
            guard let s = CGImageSourceCreateWithData(d as CFData, nil) else { return nil }
            return CGImageSourceCreateThumbnailAtIndex(s, 0, [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: 128, kCGImageSourceCreateThumbnailWithTransform: true] as CFDictionary)
        }.value
        guard let img else { ruins.insert(u); return nil }
        let n = NSImage(cgImage: img, size: NSSize(width: img.width, height: img.height))
        memoria.setObject(n, forKey: u as NSString)
        return n
    }
}

struct Logo: View {
    let item: Item
    var lado: CGFloat = 32
    @State private var img: NSImage?

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: lado * 0.2).fill(img == nil ? AnyShapeStyle(.quaternary) : AnyShapeStyle(Color(white: 0.92)))
            if let img { Image(nsImage: img).resizable().interpolation(.high).scaledToFit().padding(lado * 0.09) }
            else { Text(Texto.inicial(item.nome)).font(.system(size: lado * 0.46, weight: .semibold)) }
        }
        .frame(width: lado, height: lado)
        .accessibilityHidden(true)
        .task(id: item.logo) { img = item.logo.isEmpty ? nil : Logos.unico.pronta(item.logo); if img == nil, !item.logo.isEmpty { img = await Logos.unico.buscar(item.logo) } }
    }
}

// MARK: - Janela principal

struct Principal: View {
    @EnvironmentObject var loja: Loja
    @State private var colunas = NavigationSplitViewVisibility.all
    @State private var nova: Fonte?
    @State private var infoAte = Date.distantPast
    @State private var listaAte = Date.distantPast
    @State private var agora = Date()
    private let pulso = Timer.publish(every: 0.5, on: .main, in: .common).autoconnect()

    var body: some View {
        NavigationSplitView(columnVisibility: $colunas) {
            Lateral(nova: $nova).navigationSplitViewColumnWidth(min: 190, ideal: 215, max: 300)
        } content: {
            ListaCanais().navigationSplitViewColumnWidth(min: 250, ideal: 310, max: 460)
        } detail: {
            video
        }
        .navigationTitle(loja.tocador.atual?.nome ?? "Órion")
        .sheet(item: $nova) { Formulario(fonte: $0) }
        .sheet(item: Binding(get: { loja.novaVersao.map(VersaoTela.init) }, set: { if $0 == nil { loja.novaVersao = nil } })) { AtualizarTela(v: $0.v) }
        .alert("Órion", isPresented: Binding(get: { loja.recado != nil }, set: { if !$0 { loja.recado = nil } })) { Button("OK") {} } message: { Text(loja.recado ?? "") }
        .onAppear { Teclado.unico.ligar(tecla); if loja.fontes.isEmpty, !Painel.disponivel { nova = Fonte() } }
        .onReceive(pulso) { agora = $0 }
        // A lista chegou pelo painel: não precisa mais do formulário de boas-vindas
        .onChange(of: loja.fontes.isEmpty) { v in if !v { nova = nil } }
        .onChange(of: loja.tocador.atual) { _ in infoAte = Date().addingTimeInterval(6) }
        .onChange(of: loja.tocador.qualidade) { q in if !q.isEmpty { infoAte = Date().addingTimeInterval(5) } }
        .toolbar {
            ToolbarItemGroup {
                Button { withAnimation { colunas = colunas == .detailOnly ? .all : .detailOnly } } label: { Label(colunas == .detailOnly ? "Mostrar listas" : "Só o vídeo", systemImage: colunas == .detailOnly ? "sidebar.left" : "rectangle") }
                    .help("Só o vídeo (L)")
                Button { NSApp.keyWindow?.toggleFullScreen(nil) } label: { Label("Tela cheia", systemImage: "arrow.up.left.and.arrow.down.right") }.help("Tela cheia (F)")
            }
        }
    }

    private var video: some View {
        let t = loja.tocador
        return ZStack {
            Color.black
            VideoView(tela: t.tela)
            if t.atual == nil { Vazio(nova: $nova) }
            switch t.estado {
            case .abrindo: ProgressView().controlSize(.large).tint(.white).colorScheme(.dark)
            case .semSinal(let m):
                // Cobre a última imagem do canal anterior
                Color.black
                VStack(spacing: 8) { Text(m).font(.title2.weight(.semibold)); Text(t.aoVivo ? "Tentando de novo…" : "Escolha outro título ou tente mais tarde.").foregroundStyle(.secondary) }.colorScheme(.dark)
            default: EmptyView()
            }
            if colunas == .detailOnly, agora < listaAte { HStack { ListaRapida().padding(20); Spacer() } }
            VStack { Spacer(); if t.atual != nil, agora < infoAte || t.estado == .pausado { Faixa().padding(22).transition(.opacity) } }
        }
        .contentShape(Rectangle())
        .onTapGesture(count: 2) { NSApp.keyWindow?.toggleFullScreen(nil) }
        .onTapGesture { infoAte = Date().addingTimeInterval(5) }
        .onContinuousHover { f in if case .active = f { infoAte = max(infoAte, Date().addingTimeInterval(2.5)) } }
    }

    /** Verdadeiro se a tecla foi usada. */
    private func tecla(_ e: NSEvent) -> Bool {
        let t = loja.tocador
        let vod = t.atual != nil && !t.aoVivo
        switch e.keyCode {
        case 126, 125:
            // Com a lista à mostra e em foco, as setas são dela
            if colunas != .detailOnly, NSApp.keyWindow?.firstResponder is NSTableView { return false }
            loja.andar(e.keyCode == 125 ? 1 : -1)
            listaAte = Date().addingTimeInterval(4)
        case 123 where vod: t.irPara(t.posicao - 10); infoAte = Date().addingTimeInterval(3)
        case 124 where vod: t.irPara(t.posicao + 10); infoAte = Date().addingTimeInterval(3)
        case 49: t.alternar()
        case 3: NSApp.keyWindow?.toggleFullScreen(nil)
        case 37: withAnimation { colunas = colunas == .detailOnly ? .all : .detailOnly }
        case 36 where colunas == .detailOnly: listaAte = agora < listaAte ? .distantPast : Date().addingTimeInterval(4)
        case 34: infoAte = agora < infoAte ? .distantPast : Date().addingTimeInterval(8)
        default: return false
        }
        return true
    }
}

@MainActor
final class Teclado {
    static let unico = Teclado()
    private var monitor: Any?
    func ligar(_ f: @escaping @MainActor (NSEvent) -> Bool) {
        if let m = monitor { NSEvent.removeMonitor(m) }
        monitor = NSEvent.addLocalMonitorForEvents(matching: .keyDown) { e in
            // Não atrapalha quem está digitando, atalhos com ⌘ nem janelas abertas por cima
            guard e.modifierFlags.intersection([.command, .control, .option]).isEmpty, let w = NSApp.keyWindow, w.attachedSheet == nil, !w.isSheet, !(w.firstResponder is NSText) else { return e }
            return MainActor.assumeIsolated { f(e) } ? nil : e
        }
    }
}

struct VideoView: NSViewRepresentable {
    let tela: TelaVideo
    func makeNSView(context: Context) -> TelaVideo { tela }
    func updateNSView(_ v: TelaVideo, context: Context) {}
}

struct Vazio: View {
    @EnvironmentObject var loja: Loja
    @Binding var nova: Fonte?
    var body: some View {
        VStack(spacing: 14) {
            // Lido do próprio app: pedir ao sistema pode segurar a abertura por vários segundos
            Image(nsImage: Bundle.main.url(forResource: "Orion", withExtension: "icns").flatMap { NSImage(contentsOf: $0) } ?? NSImage()).resizable().frame(width: 128, height: 128)
            if loja.fontes.isEmpty {
                Text("Bem-vindo ao Órion").font(.title.weight(.semibold))
                Button("Adicionar lista") { nova = Fonte() }.buttonStyle(.borderedProminent).controlSize(.large)
                if !loja.painel.codigo.isEmpty {
                    Text("Ou aceite este Mac no seu painel, com o código").foregroundStyle(.secondary)
                    Text(loja.painel.codigo).font(.system(size: 34, weight: .semibold, design: .rounded)).textSelection(.enabled)
                }
            } else if !loja.carregando { Text("Escolha um canal").font(.title3).foregroundStyle(.secondary) }
        }
        .colorScheme(.dark)
    }
}

/** Informações do canal, centralizadas embaixo. */
struct Faixa: View {
    @EnvironmentObject var loja: Loja
    var body: some View {
        let t = loja.tocador
        if let i = t.atual {
            VStack(spacing: 8) {
                HStack(spacing: 12) {
                    Logo(item: i, lado: 42)
                    Spacer(minLength: 0)
                    VStack(spacing: 5) {
                        HStack(spacing: 10) {
                            if i.tipo == .canal { Text(String(format: "%03d", i.num)).monospacedDigit() }
                            Text(i.nome).lineLimit(1)
                            if !t.qualidade.isEmpty { Text(t.qualidade).font(.caption.weight(.semibold)).padding(.horizontal, 7).padding(.vertical, 3).background(.white.opacity(0.18), in: RoundedRectangle(cornerRadius: 5)) }
                        }
                        .font(.title2.weight(.semibold))
                        Text(texto(t)).font(.callout).foregroundStyle(.secondary).monospacedDigit()
                    }
                    Spacer(minLength: 0)
                    HStack(spacing: 6) {
                        Image(systemName: t.volume == 0 ? "speaker.slash.fill" : "speaker.wave.2.fill").foregroundStyle(.secondary)
                        Slider(value: Binding(get: { t.volume }, set: { t.volume = $0 }), in: 0...1).frame(width: 80).accessibilityLabel("Volume")
                    }
                }
                if t.duracao > 0 {
                    HStack {
                        Text(hora(t.posicao)); Slider(value: Binding(get: { t.posicao }, set: { t.irPara($0) }), in: 0...max(t.duracao, 1)).accessibilityLabel("Posição"); Text(hora(t.duracao))
                    }.font(.caption).monospacedDigit()
                }
            }
            .padding(14)
            .frame(maxWidth: 620)
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
            .colorScheme(.dark)
        }
    }
    private func texto(_ t: Tocador) -> String {
        if case .semSinal = t.estado { return "Sem sinal, tentando de novo" }
        if t.estado == .pausado { return "Pausado" }
        let r = [t.detalhes, t.velocidade].filter { !$0.isEmpty }.joined(separator: "  ·  ")
        return r.isEmpty ? "Carregando…" : r
    }
    private func hora(_ s: Double) -> String { let n = Int(max(0, s)); return String(format: "%d:%02d:%02d", n / 3600, n / 60 % 60, n % 60) }
}

/** Lista compacta sobre o vídeo, quando as colunas estão escondidas. */
struct ListaRapida: View {
    @EnvironmentObject var loja: Loja
    var body: some View {
        let p = loja.posicaoNaFila ?? 0, n = loja.fila.count, a = max(0, min(p - 3, n - 9))
        VStack(alignment: .leading, spacing: 2) {
            ForEach(Array(loja.fila[a..<min(n, a + 9)].enumerated()), id: \.element.id) { k, i in
                HStack(spacing: 10) {
                    Text(String(format: "%03d", i.num)).monospacedDigit().foregroundStyle(a + k == p ? .white : .secondary)
                    Logo(item: i, lado: 28)
                    Text(i.nome).lineLimit(1).fontWeight(a + k == p ? .semibold : .regular)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 10).padding(.vertical, 5)
                .background(a + k == p ? Color.accentColor : .clear, in: RoundedRectangle(cornerRadius: 8))
                .contentShape(Rectangle())
                .onTapGesture { loja.andar(a + k - p) }
            }
        }
        .padding(8).frame(width: 310)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 14))
        .colorScheme(.dark)
    }
}

// MARK: - Colunas

struct Lateral: View {
    @EnvironmentObject var loja: Loja
    @Binding var nova: Fonte?
    var body: some View {
        List(selection: Binding(get: { loja.filtro }, set: { if let f = $0 { loja.filtro = f } })) {
            Section {
                Label("Todos", systemImage: "tv").badge(loja.categorias.reduce(0) { $0 + $1.total }).tag(Filtro.todos)
                Label("Favoritos", systemImage: "star").tag(Filtro.favoritos)
            }
            Section("Categorias") {
                ForEach(loja.categorias, id: \.nome) { c in Text(c.nome).badge(c.total).tag(Filtro.categoria(c.nome)) }
            }
        }
        .listStyle(.sidebar)
        .safeAreaInset(edge: .top) {
            Picker("", selection: $loja.tipo) { ForEach(TipoItem.allCases) { Text($0.nome).tag($0) } }
                .pickerStyle(.segmented).labelsHidden().padding(.horizontal, 10).padding(.vertical, 6)
        }
        .safeAreaInset(edge: .bottom) {
            Menu {
                ForEach(loja.fontes) { f in Button { loja.usar(f) } label: { if f.id == loja.ativa { Label(f.nome, systemImage: "checkmark") } else { Text(f.nome) } } }
                Divider()
                Button("Adicionar lista…") { nova = Fonte() }
                if let f = loja.fonte {
                    Button("Atualizar canais") { Task { do { try await loja.atualizar(f); loja.recado = "\(loja.itens.count) itens atualizados." } catch { loja.recado = error.localizedDescription } } }
                    if f.painel == nil { Button("Editar \(f.nome)…") { nova = f } }
                    Button("Apagar \(f.nome)", role: .destructive) { loja.apagar(f) }
                }
                Divider()
                Toggle("Exibir canais adultos", isOn: Binding(get: { loja.mostrarAdultos }, set: { loja.exibirAdultos($0) }))
                Button("Trocar a senha dos adultos…") { loja.trocarSenha() }
                if Painel.disponivel { Text(loja.painel.nome.isEmpty ? "Painel: código \(loja.painel.codigo)" : "No painel como \(loja.painel.nome)") }
            } label: { Label(loja.fonte?.nome ?? "Nenhuma lista", systemImage: "list.bullet.rectangle") }
                .menuStyle(.borderlessButton).padding(10)
        }
    }
}

struct ListaCanais: View {
    @EnvironmentObject var loja: Loja
    @State private var sel: String?
    var body: some View {
        let l = loja.serie?.eps ?? loja.visiveis
        List(l, selection: $sel) { i in
            HStack(spacing: 10) {
                Logo(item: i)
                VStack(alignment: .leading, spacing: 1) {
                    Text(i.nome).lineLimit(1)
                    Text(i.tipo == .canal ? String(format: "%03d", i.num) : i.categoria).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer(minLength: 0)
                if loja.favoritos.contains(i.chave) { Image(systemName: "star.fill").foregroundStyle(.yellow).font(.caption).accessibilityLabel("Favorito") }
                if loja.tocador.atual?.chave == i.chave { Image(systemName: "play.fill").foregroundStyle(Color.accentColor).font(.caption).accessibilityLabel("Tocando") }
            }
            .padding(.vertical, 2)
            .contextMenu {
                Button(loja.favoritos.contains(i.chave) ? "Tirar dos favoritos" : "Favoritar") { loja.alternarFavorito(i) }
                Button(loja.adulto(i) ? "Não é adulto" : "Marcar como adulto") { loja.alternarAdulto(i) }
            }
        }
        .onChange(of: sel) { s in if let i = l.first(where: { $0.id == s }), loja.tocador.atual?.chave != i.chave || i.chave.hasPrefix("series:") { loja.abrir(i) } }
        .searchable(text: $loja.busca, placement: .sidebar, prompt: "Buscar")
        .overlay {
            if loja.carregando { ProgressView() } else if l.isEmpty { Text(vazio).foregroundStyle(.secondary).multilineTextAlignment(.center).padding() }
        }
        .safeAreaInset(edge: .top) {
            if let s = loja.serie {
                HStack { Button { loja.fecharSerie() } label: { Label("Voltar", systemImage: "chevron.left") }; Text(s.item.nome).font(.headline).lineLimit(1); Spacer() }.padding(8).background(.bar)
            }
        }
    }
    private var vazio: String {
        if loja.fontes.isEmpty { return "Adicione uma lista para começar." }
        if !loja.busca.isEmpty { return "Nada encontrado para “\(loja.busca)”." }
        if loja.filtro == .favoritos { return "Clique com o botão direito em um canal para favoritar." }
        return "Nada por aqui."
    }
}

// MARK: - Folhas

struct Formulario: View {
    @EnvironmentObject var loja: Loja
    @Environment(\.dismiss) var fechar
    @State var fonte: Fonte
    @State private var erro = ""
    @State private var ocupado = false
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(loja.fontes.contains { $0.id == fonte.id } ? "Editar lista" : "Nova lista").font(.title2.weight(.semibold))
            Picker("Tipo", selection: $fonte.tipo) { ForEach(TipoFonte.allCases) { Text($0.nome).tag($0) } }.pickerStyle(.segmented)
            Form {
                TextField("Nome", text: $fonte.nome, prompt: Text("Ex.: Casa"))
                TextField(["Link da lista", "Servidor", "Endereço do portal"][fonte.tipo.rawValue], text: $fonte.url, prompt: Text(["http://exemplo.com/lista.m3u", "http://exemplo.com:8080", "http://exemplo.com/c/"][fonte.tipo.rawValue]))
                if fonte.tipo == .xtream { TextField("Usuário", text: $fonte.usuario); SecureField("Senha", text: $fonte.senha) }
                if fonte.tipo == .portal { TextField("MAC", text: $fonte.mac, prompt: Text("00:1A:79:00:00:00")) }
            }
            if !erro.isEmpty { Text(erro).foregroundStyle(.red) }
            HStack {
                if ocupado { ProgressView().controlSize(.small); Text("Carregando a lista…").foregroundStyle(.secondary) }
                Spacer()
                Button("Cancelar") { fechar() }.keyboardShortcut(.cancelAction)
                Button("Salvar e abrir") {
                    ocupado = true; erro = ""
                    Task { do { try await loja.salvar(fonte); fechar() } catch { erro = error.localizedDescription }; ocupado = false }
                }.keyboardShortcut(.defaultAction).disabled(ocupado)
            }
        }
        .padding(20).frame(width: 480)
    }
}

struct VersaoTela: Identifiable { let v: VersaoMac; var id: Int { v.codigo } }

struct AtualizarTela: View {
    let v: VersaoMac
    @Environment(\.dismiss) var fechar
    @State private var erro = ""
    @State private var ocupado = false
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Versão \(v.nome) disponível").font(.title2.weight(.semibold))
            Text(v.novidades)
            if !erro.isEmpty { Text(erro).foregroundStyle(.red) }
            HStack {
                if ocupado { ProgressView().controlSize(.small) }
                Spacer()
                Button("Depois") { fechar() }.keyboardShortcut(.cancelAction)
                Button("Atualizar agora") { ocupado = true; Task { do { try await Atualizador.instalar(v) } catch { erro = error.localizedDescription }; ocupado = false } }.keyboardShortcut(.defaultAction).disabled(ocupado)
            }
        }
        .padding(20).frame(width: 420)
    }
}
