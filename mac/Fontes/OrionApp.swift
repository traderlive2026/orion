import SwiftUI

@main
struct OrionApp: App {
    @NSApplicationDelegateAdaptor(Ajudante.self) var ajudante
    @StateObject private var loja = Loja()

    var body: some Scene {
        Window("Órion", id: "principal") {
            Principal()
                .environmentObject(loja)
                .frame(minWidth: 820, minHeight: 480)
                .task {
                    if let b = ProcessInfo.processInfo.environment["ORION_TESTE"] { await Teste.rodar(b, loja); return }
                    try? await Task.sleep(nanoseconds: 8_000_000_000)
                    loja.novaVersao = await Atualizador.procurar()
                }
        }
        .defaultSize(width: 1240, height: 740)
        .commands {
            CommandGroup(after: .appInfo) {
                Button("Procurar atualização…") { Task { if let v = await Atualizador.procurar() { loja.novaVersao = v } else { loja.recado = "Você já tem a versão mais nova." } } }
            }
            CommandMenu("Reprodução") {
                Button("Próximo canal") { loja.andar(1) }.keyboardShortcut(.downArrow, modifiers: .command)
                Button("Canal anterior") { loja.andar(-1) }.keyboardShortcut(.upArrow, modifiers: .command)
                Button("Pausar ou continuar") { loja.tocador.alternar() }.keyboardShortcut("p")
                Button("Som sem imagem? Trocar o modo") { Tocador.trocarModo(); loja.recado = "Pronto. Feche o Órion e abra de novo." }
                Divider()
                Button("Favoritar canal") { if let i = loja.tocador.atual { loja.alternarFavorito(i) } }.keyboardShortcut("d")
            }
        }
    }
}

final class Ajudante: NSObject, NSApplicationDelegate {
    func applicationShouldTerminateAfterLastWindowClosed(_ s: NSApplication) -> Bool { true }
    func applicationDidFinishLaunching(_ n: Notification) { NSApp.setActivationPolicy(.regular); NSApp.activate(ignoringOtherApps: true) }
}
