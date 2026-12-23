import AppCore
import PythonEngine
import SwiftUI
import UIKit

/// Zone de texte pour le code : couleurs, numéros de ligne, décalage automatique.
struct CodeEditor: UIViewRepresentable {
    @Binding var text: String
    @Binding var selection: NSRange
    /// Ligne en cours d'exécution, à partir de 1.
    let activeLine: Int?
    let errorLine: Int?

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> CodeTextView {
        let view = CodeTextView()
        view.delegate = context.coordinator
        view.setCode(text, selection: selection)
        return view
    }

    func updateUIView(_ view: CodeTextView, context: Context) {
        context.coordinator.parent = self
        // Pendant une saisie composée, ne pas toucher au texte.
        if view.markedTextRange == nil, view.text != text {
            view.setCode(text, selection: selection)
        }
        view.mark(active: activeLine, error: errorLine)
    }

    @MainActor
    final class Coordinator: NSObject, UITextViewDelegate {
        var parent: CodeEditor

        init(_ parent: CodeEditor) { self.parent = parent }

        func textViewDidChange(_ textView: UITextView) {
            (textView as? CodeTextView)?.refresh()
            publish(textView)
        }

        func textViewDidChangeSelection(_ textView: UITextView) {
            // Le texte et le curseur changent ensemble dans `textViewDidChange` pendant une saisie.
            guard (textView as? CodeTextView)?.isLoading != true, textView.text == parent.text, parent.selection != textView.selectedRange else { return }
            parent.selection = textView.selectedRange
        }

        private func publish(_ textView: UITextView) {
            parent.selection = textView.selectedRange
            parent.text = textView.text
        }

        func textView(_ textView: UITextView, shouldChangeTextIn range: NSRange, replacementText: String) -> Bool {
            let edit: CodeEditing.Edit?
            switch replacementText {
            case "\n":
                edit = CodeEditing.newline(in: textView.text, selection: range)
            case "\t":
                edit = CodeEditing.tab(at: range)
            case "" where range.length == 1 && textView.selectedRange.length == 0:
                edit = CodeEditing.backspace(in: textView.text, selection: textView.selectedRange)
            default:
                edit = nil
            }
            guard let edit, let view = textView as? CodeTextView else { return true }
            view.apply(edit)
            publish(view)
            return false
        }
    }
}

/// `UITextView` avec une marge de numéros de ligne et une ligne surlignée.
final class CodeTextView: UITextView {
    static let codeFont = UIFont.monospacedSystemFont(ofSize: 20, weight: .medium)
    private static let gutterWidth: CGFloat = 52

    private let gutter = LineNumberView()
    private let activeMark = UIView()
    private let errorMark = UIView()
    /// Vrai pendant que l'app remplace le texte : le curseur n'est alors pas celui de l'utilisateur.
    private(set) var isLoading = false
    private var activeLine: Int?
    private var errorLine: Int?

    init() {
        // Pile TextKit 1 explicite : la marge a besoin des positions du `NSLayoutManager`.
        let storage = NSTextStorage()
        let layout = NSLayoutManager()
        let container = NSTextContainer(size: CGSize(width: 0, height: CGFloat.greatestFiniteMagnitude))
        container.widthTracksTextView = true
        storage.addLayoutManager(layout)
        layout.addTextContainer(container)
        super.init(frame: .zero, textContainer: container)

        backgroundColor = .clear
        tintColor = UIColor(Theme.star)
        font = Self.codeFont
        keyboardAppearance = .dark
        autocorrectionType = .no
        autocapitalizationType = .none
        spellCheckingType = .no
        smartQuotesType = .no
        smartDashesType = .no
        smartInsertDeleteType = .no
        inlinePredictionType = .no
        alwaysBounceVertical = true
        textContainerInset = UIEdgeInsets(top: 16, left: Self.gutterWidth + 6, bottom: 40, right: 16)
        accessibilityLabel = tr("Code Python", "Python code")

        activeMark.backgroundColor = UIColor(Theme.star).withAlphaComponent(0.22)
        errorMark.backgroundColor = UIColor.systemRed.withAlphaComponent(0.30)
        for mark in [activeMark, errorMark] {
            mark.isUserInteractionEnabled = false
            mark.isHidden = true
            insertSubview(mark, at: 0)
        }
        gutter.textView = self
        gutter.backgroundColor = .clear
        gutter.isOpaque = false
        gutter.isUserInteractionEnabled = false
        gutter.contentMode = .redraw
        addSubview(gutter)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("non utilisé") }

    override func layoutSubviews() {
        super.layoutSubviews()
        // La marge suit la partie visible, pour ne dessiner que les lignes affichées.
        let frame = CGRect(x: 0, y: contentOffset.y, width: Self.gutterWidth, height: bounds.height)
        if gutter.frame != frame {
            gutter.frame = frame
            gutter.setNeedsDisplay()
        }
        placeMarks()
    }

    func setCode(_ code: String, selection: NSRange) {
        isLoading = true
        defer { isLoading = false }
        text = code
        let length = code.utf16.count
        selectedRange = NSRange(location: min(selection.location, length), length: 0)
        refresh()
    }

    #if DEBUG
    /// Captures d'écran automatiques : « -saisieDemo "…" » tape ce texte, touche par touche.
    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard window != nil, let demo = UserDefaults.standard.string(forKey: "saisieDemo") else { return }
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            becomeFirstResponder()
            for key in demo.replacingOccurrences(of: "\\n", with: "\n") {
                if delegate?.textView?(self, shouldChangeTextIn: selectedRange, replacementText: String(key)) ?? true {
                    insertText(String(key))
                }
                try? await Task.sleep(nanoseconds: 40_000_000)
            }
        }
    }
    #endif

    func apply(_ edit: CodeEditing.Edit) {
        textStorage.replaceCharacters(in: edit.range, with: edit.replacement)
        selectedRange = NSRange(location: edit.cursor, length: 0)
        refresh()
        scrollRangeToVisible(selectedRange)
    }

    /// Recalcule couleurs et numéros après un changement de texte.
    func refresh() {
        let whole = NSRange(location: 0, length: textStorage.length)
        textStorage.beginEditing()
        textStorage.setAttributes([.font: Self.codeFont, .foregroundColor: UIColor.white], range: whole)
        for item in CodeEditing.highlights(in: textStorage.string) where NSMaxRange(item.range) <= whole.length {
            textStorage.addAttribute(.foregroundColor, value: Self.color(for: item.kind), range: item.range)
        }
        textStorage.endEditing()
        typingAttributes = [.font: Self.codeFont, .foregroundColor: UIColor.white]
        gutter.setNeedsDisplay()
        setNeedsLayout()
    }

    private static func color(for kind: CodeEditing.Highlight) -> UIColor {
        switch kind {
        case .keyword: return UIColor(red: 1.00, green: 0.55, blue: 0.75, alpha: 1)
        case .builtin: return UIColor(red: 0.45, green: 0.80, blue: 1.00, alpha: 1)
        case .string: return UIColor(red: 0.62, green: 0.88, blue: 0.50, alpha: 1)
        case .number: return UIColor(red: 1.00, green: 0.75, blue: 0.40, alpha: 1)
        case .comment: return UIColor(white: 0.62, alpha: 1)
        }
    }

    func mark(active: Int?, error: Int?) {
        guard active != activeLine || error != errorLine else { return }
        activeLine = active
        errorLine = error
        setNeedsLayout()
    }

    private func placeMarks() {
        for (mark, line) in [(activeMark, activeLine), (errorMark, errorLine)] {
            guard let line, let rect = lineRect(line) else {
                mark.isHidden = true
                continue
            }
            mark.isHidden = false
            mark.frame = rect
            sendSubviewToBack(mark)
        }
    }

    /// Bande occupée par une ligne du code, en coordonnées du contenu.
    private func lineRect(_ number: Int) -> CGRect? {
        var result: CGRect?
        enumerateLines { index, rect in
            if index == number { result = CGRect(x: 0, y: rect.minY, width: max(bounds.width, 1), height: rect.height) }
            return index < number
        }
        return result
    }

    /// Parcourt les lignes du code (et non les lignes affichées) tant que `body` rend vrai.
    fileprivate func enumerateLines(_ body: (Int, CGRect) -> Bool) {
        let string = textStorage.string as NSString
        var location = 0
        var number = 1
        while location < string.length {
            let range = string.lineRange(for: NSRange(location: location, length: 0))
            let glyphs = layoutManager.glyphRange(forCharacterRange: range, actualCharacterRange: nil)
            var rect = layoutManager.lineFragmentRect(forGlyphAt: glyphs.location, effectiveRange: nil)
            if glyphs.length > 1 {
                rect = rect.union(layoutManager.lineFragmentRect(forGlyphAt: NSMaxRange(glyphs) - 1, effectiveRange: nil))
            }
            guard body(number, rect.offsetBy(dx: 0, dy: textContainerInset.top)) else { return }
            location = NSMaxRange(range)
            number += 1
        }
        // Dernière ligne vide, ou texte vide.
        if string.length == 0 || string.character(at: string.length - 1) == 10 {
            var rect = layoutManager.extraLineFragmentRect
            if rect.height == 0 { rect.size.height = Self.codeFont.lineHeight }
            _ = body(number, rect.offsetBy(dx: 0, dy: textContainerInset.top))
        }
    }
}

private final class LineNumberView: UIView {
    weak var textView: CodeTextView?

    override func draw(_ rect: CGRect) {
        guard let textView else { return }
        let attributes: [NSAttributedString.Key: Any] = [
            .font: UIFont.monospacedDigitSystemFont(ofSize: 16, weight: .regular),
            .foregroundColor: UIColor(white: 0.55, alpha: 1),
        ]
        let offset = frame.minY
        textView.enumerateLines { number, line in
            if line.maxY >= offset {
                let label = "\(number)" as NSString
                let size = label.size(withAttributes: attributes)
                label.draw(at: CGPoint(x: bounds.width - size.width - 10,
                                       y: line.minY - offset + (CodeTextView.codeFont.lineHeight - size.height) / 2),
                           withAttributes: attributes)
            }
            return line.minY < offset + bounds.height
        }
    }
}
