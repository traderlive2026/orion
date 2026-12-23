import AppKit
import AVFoundation
import VLCKit

/** Toca os canais. HLS e MP4 usam o reprodutor da Apple (leve, com H.265 pelo chip); o resto usa o VLC. */
@MainActor
final class Tocador: NSObject, ObservableObject {
    enum Estado: Equatable { case parado, abrindo, tocando, pausado, semSinal(String) }

    @Published private(set) var estado = Estado.parado
    @Published private(set) var atual: Item?
    @Published private(set) var detalhes = ""
    @Published private(set) var qualidade = ""
    @Published private(set) var velocidade = ""
    @Published private(set) var posicao = 0.0
    @Published private(set) var duracao = 0.0
    @Published var volume: Float = UserDefaults.standard.object(forKey: "volume") as? Float ?? 1 {
        didSet { UserDefaults.standard.set(volume, forKey: "volume"); aplicarVolume() }
    }
    private(set) var travadas = 0
    private(set) var desde = Date()
    private(set) var usandoVLC = false

    let tela = TelaVideo()
    private let av = AVPlayer()
    /** Como o VLC desenha o vídeo: "a" é o normal; os outros são para um Mac em que a imagem não apareça. */
    static let modo = UserDefaults.standard.string(forKey: "modoImagem") ?? "a"
    static func trocarModo() { UserDefaults.standard.set(["a": "b", "b": "c"][modo] ?? "a", forKey: "modoImagem") }
    private let vlc = modo == "c" ? VLCMediaPlayer(options: ["--vout=caopengllayer"]) : VLCMediaPlayer()
    private var fonte: Fonte?
    private var trans: Transmissao?
    private var pedido = 0
    private var falhas = 0
    private var naReserva = false
    private var forcarVLC = false
    private var abriu = false
    private var esperandoDesde: Date?
    private var bytes: (Date, Double)?
    private var observadores: [NSKeyValueObservation] = []
    private var avisos: [NSObjectProtocol] = []
    private var relogio: Timer?
    private var acordado: NSObjectProtocol?
    // O que funcionou em cada lista, para o próximo canal já abrir do jeito certo
    private var prefereReserva = Set<UUID>()
    private var soVLC = Set<String>()
    private var semImagem = 0
    private var contada = true
    private var ultimaPosicao = 0.0
    private var paradaDesde: Date?
    private var trocas: [String: Int] = [:]

    var comSinal: Bool { if case .semSinal = estado { return false }; return falhas < 2 }
    var aoVivo: Bool { atual?.tipo == .canal }

    override init() {
        super.init()
        tela.camada.player = av
        av.automaticallyWaitsToMinimizeStalling = true
        av.preventsDisplaySleepDuringVideoPlayback = true
        vlc.drawable = tela.vlc
        vlc.delegate = self
        observadores.append(av.observe(\.timeControlStatus) { [weak self] _, _ in Task { @MainActor in self?.avMudou() } })
        relogio = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in Task { @MainActor in self?.medir() } }
        aplicarVolume()
    }

    private func aplicarVolume() { av.volume = volume; vlc.audio?.volume = Int32(volume * 100) }

    /** [espera] evita abrir todos os canais do caminho quando a pessoa segura a seta. */
    func tocar(_ i: Item, _ f: Fonte, espera: Double = 0) {
        if atual != nil || estado != .parado { pararMotores() }
        atual = i; fonte = f
        falhas = 0; travadas = 0; desde = Date(); abriu = false; forcarVLC = false
        naReserva = prefereReserva.contains(f.id)
        detalhes = ""; qualidade = ""; velocidade = ""; posicao = 0; duracao = 0
        estado = .abrindo
        pedido += 1
        let n = pedido
        Task { @MainActor in
            if espera > 0 { try? await Task.sleep(nanoseconds: UInt64(espera * 1e9)) }
            if n == pedido { await buscar(n) }
        }
    }

    private func buscar(_ n: Int) async {
        guard let i = atual, let f = fonte else { return }
        do {
            let t = try await Catalogo.unico.transmissao(i, f)
            guard n == pedido else { return }
            trans = t
            abrir()
        } catch { if n == pedido { tentarDeNovo(error.localizedDescription) } }
    }

    private func abrir() {
        guard let t = trans else { return }
        let url = naReserva ? t.reserva ?? t.url : t.url
        esperandoDesde = Date()
        bytes = nil
        let e = url.pathExtension.lowercased()
        semImagem = 0
        usandoVLC = forcarVLC || soVLC.contains(url.host ?? "") || !["m3u8", "mp4", "mov", "m4v"].contains(e)
        tela.mostrar(vlc: usandoVLC)
        if usandoVLC {
            let m = VLCMedia(url: url)
            m.addOption(":network-caching=\(1500 + min(travadas, 5) * 1500)")
            m.addOption(":http-reconnect")
            m.addOption(":http-user-agent=" + (t.cabecalhos.first { $0.key.lowercased() == "user-agent" }?.value ?? Rede.agente))
            if let r = t.cabecalhos.first(where: { ["referer", "referrer"].contains($0.key.lowercased()) })?.value { m.addOption(":http-referrer=" + r) }
            vlc.media = m
            vlc.play()
            aplicarVolume()
        } else {
            var c = t.cabecalhos
            if !c.keys.contains(where: { $0.lowercased() == "user-agent" }) { c["User-Agent"] = Rede.agente }
            let item = AVPlayerItem(asset: AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": c]))
            // Guarda mais vídeo a cada travada: em internet fraca, menos pausas
            item.preferredForwardBufferDuration = Double(8 + min(travadas, 5) * 6)
            avisos.forEach(NotificationCenter.default.removeObserver)
            avisos = [
                NotificationCenter.default.addObserver(forName: .AVPlayerItemFailedToPlayToEndTime, object: item, queue: .main) { [weak self] _ in Task { @MainActor in self?.falhou() } },
                NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in Task { @MainActor in self?.acabou() } },
            ]
            observadores = Array(observadores.prefix(1))
            observadores.append(item.observe(\.status) { [weak self, weak item] _, _ in
                Task { @MainActor in if item?.status == .failed, self?.av.currentItem === item { self?.falhou() } }
            })
            av.replaceCurrentItem(with: item)
            av.play()
        }
    }

    private func avMudou() {
        guard !usandoVLC, av.currentItem != nil else { return }
        switch av.timeControlStatus {
        case .playing: tocou()
        case .waitingToPlayAtSpecifiedRate: esperou()
        case .paused: if estado == .tocando { estado = .pausado }
        @unknown default: break
        }
    }

    private func tocou() {
        esperandoDesde = nil
        falhas = 0
        abriu = true
        estado = .tocando
        if let f = fonte { if naReserva { prefereReserva.insert(f.id) } else { prefereReserva.remove(f.id) } }
        if acordado == nil { acordado = ProcessInfo.processInfo.beginActivity(options: [.userInitiated, .idleDisplaySleepDisabled], reason: "Vídeo") }
    }

    private func esperou() {
        if esperandoDesde == nil { esperandoDesde = Date(); contada = !abriu }
        if estado == .tocando { estado = .abrindo }
    }

    private func acabou() { if aoVivo { falhou() } else { estado = .pausado; soltarTela() } }

    private func falhou() {
        guard atual != nil else { return }
        esperandoDesde = nil
        // O reprodutor da Apple recusou: o VLC abre quase tudo
        if !usandoVLC, !forcarVLC { forcarVLC = true; av.replaceCurrentItem(with: nil); abrir(); return }
        if !naReserva, trans?.reserva != nil { naReserva = true; forcarVLC = false; vlc.stop(); abrir(); return }
        tentarDeNovo("Sem sinal neste canal")
    }

    /** Guarda o servidor, para os próximos canais dele já abrirem direto no VLC. */
    private func trocarParaVLC() {
        if let u = trans.map({ naReserva ? $0.reserva ?? $0.url : $0.url }), let h = u.host { trocas[h, default: 0] += 1; if trocas[h]! >= 3 { soVLC.insert(h) } }
        forcarVLC = true
        av.replaceCurrentItem(with: nil)
        estado = .abrindo
        abrir()
    }

    private func destravar() {
        travadas += 1
        let v = forcarVLC
        pararMotores()
        forcarVLC = v
        estado = .abrindo
        abrir()
    }

    private func tentarDeNovo(_ motivo: String) {
        falhas += 1
        pararMotores()
        if falhas > 1 { estado = .semSinal(motivo) }
        if !aoVivo, falhas > 3 { return }
        let n = pedido, espera = min(0.4 * pow(2, Double(min(falhas, 6))), 15)
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: UInt64(espera * 1e9))
            guard n == pedido else { return }
            naReserva = false; forcarVLC = false
            await buscar(n)
        }
    }

    private func pararMotores() {
        av.replaceCurrentItem(with: nil)
        if vlc.isPlaying || vlc.media != nil { vlc.stop() }
        esperandoDesde = nil
    }

    private func soltarTela() { if let a = acordado { ProcessInfo.processInfo.endActivity(a); acordado = nil } }

    func parar() { pedido += 1; pararMotores(); atual = nil; estado = .parado; soltarTela() }

    func alternar() {
        guard atual != nil else { return }
        if estado == .tocando {
            if usandoVLC { vlc.pause() } else { av.pause() }
            estado = .pausado
            soltarTela()
        } else if estado == .pausado {
            // Ao vivo pausado há tempo demais já saiu do ar: abre de novo
            if aoVivo { if let i = atual, let f = fonte { tocar(i, f) } } else if usandoVLC { vlc.play() } else { av.play() }
        }
    }

    func irPara(_ s: Double) {
        guard duracao > 0 else { return }
        posicao = min(max(0, s), duracao)
        if usandoVLC { vlc.time = VLCTime(int: Int32(posicao * 1000)) } else { av.seek(to: CMTime(seconds: posicao, preferredTimescale: 600)) }
    }

    private func medir() {
        guard atual != nil else { return }
        if let d = esperandoDesde {
            let s = Date().timeIntervalSince(d)
            // Oscilação de menos de um segundo não é travada
            if !contada, s > 0.8 { contada = true; travadas += 1 }
            // Servidor que aceita a conexão e não manda nada
            if s > 15 { falhou(); return }
            // H.265 em HLS comum: o reprodutor da Apple recebe o vídeo e nunca abre, sem dar erro
            if !usandoVLC, !abriu, s > 7, (av.currentItem?.accessLog()?.events.reduce(0) { $0 + $1.numberOfBytesTransferred } ?? 0) > 500_000 { trocarParaVLC(); return }
            // O VLC às vezes desiste sem avisar
            if usandoVLC, s > 2, [.stopped, .ended, .error].contains(vlc.state) { falhou(); return }
        }
        guard estado == .tocando else { return }
        var tam = CGSize.zero, codec = "", fps = 0.0, total = 0.0
        if usandoVLC {
            tam = vlc.videoSize
            for t in (vlc.media?.tracksInformation as? [[String: Any]] ?? []) where t[VLCMediaTracksInformationType] as? String == VLCMediaTracksInformationTypeVideo {
                codec = Self.nome(UInt32(truncatingIfNeeded: (t[VLCMediaTracksInformationCodec] as? NSNumber)?.int64Value ?? 0).littleEndian, invertido: true)
                let a = (t[VLCMediaTracksInformationFrameRate] as? NSNumber)?.doubleValue ?? 0, b = (t[VLCMediaTracksInformationFrameRateDenominator] as? NSNumber)?.doubleValue ?? 0
                if b > 0 { fps = a / b }
            }
            total = Double(vlc.media?.numberOfReadBytesOnInput ?? 0)
            posicao = Double(vlc.time.intValue) / 1000
            duracao = aoVivo ? 0 : Double(vlc.media?.length.intValue ?? 0) / 1000
        } else if let i = av.currentItem {
            tam = i.presentationSize
            if let t = i.tracks.first(where: { $0.assetTrack?.mediaType == .video }) {
                fps = Double(t.currentVideoFrameRate)
                if let d = (t.assetTrack?.formatDescriptions as? [CMFormatDescription])?.first { codec = Self.nome(CMFormatDescriptionGetMediaSubType(d), invertido: false) }
            }
            total = i.accessLog()?.events.reduce(0) { $0 + Double(max(0, $1.numberOfBytesTransferred)) } ?? 0
            posicao = i.currentTime().seconds.isFinite ? i.currentTime().seconds : 0
            duracao = i.duration.seconds.isFinite && !aoVivo ? i.duration.seconds : 0
        }
        // Som sem imagem no reprodutor da Apple: tenta o VLC
        if !usandoVLC, tam.width == 0 { semImagem += 1; if semImagem >= 3 { trocarParaVLC(); return } }
        // Diz que está tocando, mas o vídeo não anda: abre o canal de novo sozinho
        if posicao != ultimaPosicao { ultimaPosicao = posicao; paradaDesde = nil }
        else if let d = paradaDesde { if Date().timeIntervalSince(d) > 5 { paradaDesde = nil; if aoVivo { destravar() } } }
        else { paradaDesde = Date() }
        if tam.width > 0 {
            let w = Int(tam.width), h = Int(tam.height)
            qualidade = Texto.qualidade(w, h)
            detalhes = (["\(w) × \(h)", codec] + (fps > 1 ? ["\(Int(fps.rounded())) fps"] : [])).filter { !$0.isEmpty }.joined(separator: "  ·  ")
        }
        // Média de pelo menos 4 segundos, porque o vídeo chega em blocos
        if let (q, b) = bytes {
            let s = Date().timeIntervalSince(q)
            if s >= 4 { velocidade = Texto.velocidade(max(0, total - b) * 8 / s); bytes = (Date(), total) }
        } else { bytes = (Date(), total) }
    }

    private static func nome(_ c: UInt32, invertido: Bool) -> String {
        var b = [UInt8((c >> 24) & 255), UInt8((c >> 16) & 255), UInt8((c >> 8) & 255), UInt8(c & 255)]
        if invertido { b.reverse() }
        switch String(bytes: b, encoding: .ascii)?.lowercased() ?? "" {
        case "avc1", "avc3", "h264": return "H.264"
        case "hvc1", "hev1", "hevc": return "H.265"
        case "mp2v", "mpgv", "mpeg": return "MPEG-2"
        case "av01": return "AV1"
        case "vp09", "vp90": return "VP9"
        default: return ""
        }
    }
}

extension Tocador: VLCMediaPlayerDelegate {
    nonisolated func mediaPlayerStateChanged(_ n: Notification) {
        Task { @MainActor in
            guard usandoVLC, atual != nil else { return }
            switch vlc.state {
            case .playing: tocou()
            case .buffering: if !vlc.isPlaying { esperou() }
            case .error: falhou()
            case .ended: acabou()
            default: break
            }
        }
    }

    nonisolated func mediaPlayerTimeChanged(_ n: Notification) {
        Task { @MainActor in if usandoVLC, atual != nil, estado == .abrindo { tocou() } }
    }
}

/** Área do vídeo, com as duas camadas; só uma aparece por vez. */
final class TelaVideo: NSView {
    let camada = AVPlayerLayer()
    let vlc: NSView = Tocador.modo == "a" ? VLCVideoView() : NSView()
    private let apple = NSView()

    init() {
        super.init(frame: .zero)
        wantsLayer = true
        layer?.backgroundColor = NSColor.black.cgColor
        apple.wantsLayer = true
        camada.videoGravity = .resizeAspect
        apple.layer?.addSublayer(camada)
        for v in [apple, vlc] as [NSView] { v.autoresizingMask = [.width, .height]; addSubview(v) }
        vlc.isHidden = true
    }
    required init?(coder: NSCoder) { fatalError() }

    func mostrar(vlc v: Bool) { vlc.isHidden = !v; apple.isHidden = v }

    override func layout() {
        super.layout()
        apple.frame = bounds
        vlc.frame = bounds
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        camada.frame = apple.bounds
        CATransaction.commit()
    }
}
