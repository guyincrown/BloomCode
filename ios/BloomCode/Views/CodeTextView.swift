import SwiftUI
import UIKit

struct CodeTextView: UIViewRepresentable {
    @Binding var text: String
    let language: Language
    let fontSize: CGFloat
    let tabSize: Int
    let wrap: Bool
    let dark: Bool
    let background: UIColor
    let accent: UIColor
    let findTick: Int

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> UITextView {
        let tv = UITextView()
        tv.delegate = context.coordinator
        tv.autocorrectionType = .no
        tv.autocapitalizationType = .none
        tv.smartQuotesType = .no
        tv.smartDashesType = .no
        tv.smartInsertDeleteType = .no
        tv.spellCheckingType = .no
        tv.alwaysBounceVertical = true
        tv.keyboardDismissMode = .interactive
        tv.textContainerInset = UIEdgeInsets(top: 12, left: 8, bottom: 12, right: 8)
        tv.isFindInteractionEnabled = true
        tv.inputAccessoryView = context.coordinator.makeBar(tv)
        tv.text = text
        context.coordinator.sig = signature
        applyStyle(tv)
        context.coordinator.highlight(tv)
        return tv
    }

    private var signature: String { "\(fontSize)|\(dark)|\(language.label)" }

    private func applyStyle(_ tv: UITextView) {
        tv.backgroundColor = background
        tv.tintColor = accent
        tv.keyboardAppearance = dark ? .dark : .light
        if wrap {
            tv.textContainer.widthTracksTextView = true
            tv.textContainer.lineBreakMode = .byWordWrapping
        } else {
            tv.textContainer.widthTracksTextView = false
            tv.textContainer.size = CGSize(width: 6000, height: CGFloat.greatestFiniteMagnitude)
            tv.textContainer.lineBreakMode = .byClipping
        }
    }

    func updateUIView(_ tv: UITextView, context: Context) {
        let c = context.coordinator
        c.parent = self
        var needs = false
        if tv.text != text {
            tv.text = text
            needs = true
        }
        if c.sig != signature {
            c.sig = signature
            needs = true
        }
        applyStyle(tv)
        if needs {
            c.highlight(tv)
            c.refreshSuggestions(tv)
        }
        if c.findTick != findTick {
            c.findTick = findTick
            if findTick > 0 {
                tv.becomeFirstResponder()
                tv.findInteraction?.presentFindNavigator(showingReplace: true)
            }
        }
    }

    final class Coordinator: NSObject, UITextViewDelegate {
        var parent: CodeTextView
        var sig = ""
        var findTick = 0
        var programmatic = false
        private let suggestionStack = UIStackView()
        private let suggestionScroll = UIScrollView()

        init(_ p: CodeTextView) { parent = p }

        func highlight(_ tv: UITextView) {
            let text = tv.text ?? ""
            let ns = text as NSString
            let full = NSRange(location: 0, length: ns.length)
            let font = UIFont.monospacedSystemFont(ofSize: parent.fontSize, weight: .regular)
            let base = parent.dark ? UIColor(hex: 0xE6E6E9) : UIColor(hex: 0x1C1C1E)
            let storage = tv.textStorage
            storage.beginEditing()
            storage.setAttributes([.font: font, .foregroundColor: base], range: full)
            for s in Highlighter.highlight(text, parent.language) {
                let end = min(s.end, ns.length)
                if s.start >= end { continue }
                storage.addAttribute(.foregroundColor, value: SyntaxColors.color(s.kind, dark: parent.dark),
                                     range: NSRange(location: s.start, length: end - s.start))
            }
            storage.endEditing()
            tv.typingAttributes = [.font: font, .foregroundColor: base]
        }

        func textViewDidChange(_ tv: UITextView) {
            parent.text = tv.text
            highlight(tv)
            refreshSuggestions(tv)
        }

        func textViewDidChangeSelection(_ tv: UITextView) { refreshSuggestions(tv) }

        // MARK: Autocomplete

        func refreshSuggestions(_ tv: UITextView) {
            suggestionStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
            suggestionScroll.contentOffset = .zero
            let sel = tv.selectedRange
            guard sel.length == 0 else { return }
            let result = Completion.suggest(tv.text ?? "", cursor: sel.location, language: parent.language)
            for item in result.items {
                var cfg = UIButton.Configuration.tinted()
                cfg.title = item.label
                cfg.baseForegroundColor = .label
                cfg.baseBackgroundColor = parent.accent
                cfg.contentInsets = NSDirectionalEdgeInsets(top: 5, leading: 10, bottom: 5, trailing: 10)
                let b = UIButton(configuration: cfg, primaryAction: UIAction { [weak self, weak tv] _ in
                    guard let self = self, let tv = tv else { return }
                    self.accept(item, prefix: result.prefix, in: tv)
                })
                b.accessibilityHint = item.detail
                suggestionStack.addArrangedSubview(b)
            }
        }

        private func accept(_ item: Suggestion, prefix: String, in tv: UITextView) {
            let cursor = tv.selectedRange.location
            let length = prefix.utf16.count
            guard cursor >= length,
                  let from = tv.position(from: tv.beginningOfDocument, offset: cursor - length),
                  let to = tv.position(from: tv.beginningOfDocument, offset: cursor),
                  let range = tv.textRange(from: from, to: to) else { return }
            let ns = (tv.text ?? "") as NSString
            let line = ns.substring(with: ns.lineRange(for: NSRange(location: cursor - length, length: 0)))
            let indent = String(line.prefix(while: { $0 == " " || $0 == "\t" }))
            var insert = item.insert.replacingOccurrences(of: "\n", with: "\n" + indent)
            let marker = (insert as NSString).range(of: "$0").location
            insert = insert.replacingOccurrences(of: "$0", with: "")
            tv.replace(range, withText: insert)
            let caret = cursor - length + (marker == NSNotFound ? insert.utf16.count : marker)
            tv.selectedRange = NSRange(location: caret, length: 0)
            textViewDidChange(tv)
        }

        private func closer(_ s: String) -> String? {
            switch s {
            case "{": return "}"
            case "(": return ")"
            case "[": return "]"
            default: return nil
            }
        }

        func textView(_ tv: UITextView, shouldChangeTextIn range: NSRange, replacementText s: String) -> Bool {
            if programmatic { return true }
            let ns = (tv.text ?? "") as NSString
            let unit = String(repeating: " ", count: parent.tabSize)

            if s == "\n" {
                let lineRange = ns.lineRange(for: NSRange(location: range.location, length: 0))
                let line = ns.substring(with: lineRange)
                let indent = String(line.prefix(while: { $0 == " " || $0 == "\t" }))
                let before = range.location > 0 ? ns.substring(with: NSRange(location: range.location - 1, length: 1)) : ""
                let after = range.location < ns.length ? ns.substring(with: NSRange(location: range.location, length: 1)) : ""
                programmatic = true
                defer { programmatic = false }
                if let cl = closer(before), cl == after {
                    tv.insertText("\n" + indent + unit + "\n" + indent)
                    if let end = tv.selectedTextRange?.end,
                       let pos = tv.position(from: end, offset: -(indent.count + 1)) {
                        tv.selectedTextRange = tv.textRange(from: pos, to: pos)
                    }
                } else if closer(before) != nil {
                    tv.insertText("\n" + indent + unit)
                } else {
                    tv.insertText("\n" + indent)
                }
                return false
            }

            if range.length == 0, s.count == 1 {
                let after = range.location < ns.length ? ns.substring(with: NSRange(location: range.location, length: 1)) : ""
                if let cl = closer(s) {
                    let okNext = after.isEmpty || after == "\n" || after == " " || after == ")" || after == "]" || after == "}" || after == ";" || after == ","
                    if okNext {
                        programmatic = true
                        defer { programmatic = false }
                        tv.insertText(s + cl)
                        if let end = tv.selectedTextRange?.end, let pos = tv.position(from: end, offset: -1) {
                            tv.selectedTextRange = tv.textRange(from: pos, to: pos)
                        }
                        return false
                    }
                } else if (s == ")" || s == "]" || s == "}") && after == s {
                    if let end = tv.selectedTextRange?.end, let pos = tv.position(from: end, offset: 1) {
                        tv.selectedTextRange = tv.textRange(from: pos, to: pos)
                    }
                    return false
                }
            }
            return true
        }

        // MARK: Symbol bar above the keyboard

        func makeBar(_ tv: UITextView) -> UIView {
            let bar = UIView(frame: CGRect(x: 0, y: 0, width: 320, height: 84))
            bar.autoresizingMask = .flexibleWidth
            bar.backgroundColor = UIColor.secondarySystemBackground
            suggestionScroll.frame = CGRect(x: 0, y: 0, width: 320, height: 40)
            suggestionScroll.autoresizingMask = .flexibleWidth
            suggestionScroll.showsHorizontalScrollIndicator = false
            bar.addSubview(suggestionScroll)
            suggestionStack.axis = .horizontal
            suggestionStack.spacing = 6
            suggestionStack.translatesAutoresizingMaskIntoConstraints = false
            suggestionScroll.addSubview(suggestionStack)
            NSLayoutConstraint.activate([
                suggestionStack.leadingAnchor.constraint(equalTo: suggestionScroll.contentLayoutGuide.leadingAnchor, constant: 8),
                suggestionStack.trailingAnchor.constraint(equalTo: suggestionScroll.contentLayoutGuide.trailingAnchor, constant: -8),
                suggestionStack.centerYAnchor.constraint(equalTo: suggestionScroll.frameLayoutGuide.centerYAnchor),
            ])
            let scroll = UIScrollView(frame: CGRect(x: 0, y: 40, width: 320, height: 44))
            scroll.autoresizingMask = .flexibleWidth
            scroll.showsHorizontalScrollIndicator = false
            bar.addSubview(scroll)
            let stack = UIStackView()
            stack.axis = .horizontal
            stack.spacing = 6
            stack.translatesAutoresizingMaskIntoConstraints = false
            scroll.addSubview(stack)
            NSLayoutConstraint.activate([
                stack.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor, constant: 8),
                stack.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor, constant: -8),
                stack.centerYAnchor.constraint(equalTo: scroll.frameLayoutGuide.centerYAnchor),
            ])
            func add(_ title: String, _ action: @escaping () -> Void) {
                var cfg = UIButton.Configuration.gray()
                cfg.title = title
                cfg.baseForegroundColor = .label
                cfg.contentInsets = NSDirectionalEdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12)
                let b = UIButton(configuration: cfg, primaryAction: UIAction { _ in action() })
                stack.addArrangedSubview(b)
            }
            add("Tab") { [weak self, weak tv] in
                guard let self = self else { return }
                tv?.insertText(String(repeating: " ", count: self.parent.tabSize))
            }
            add("↶") { [weak tv] in tv?.undoManager?.undo() }
            add("↷") { [weak tv] in tv?.undoManager?.redo() }
            for sym in ["{", "}", "(", ")", "[", "]", "<", ">", "\"", "'", ";", ":", "=", "/", "\\", "`", "#", "$", "&", "|", "!", "?", ".", ",", "_", "-", "+", "*", "%"] {
                add(sym) { [weak tv] in tv?.insertText(sym) }
            }
            add("⌄") { [weak tv] in tv?.resignFirstResponder() }
            return bar
        }
    }
}
