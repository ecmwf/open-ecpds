import Foundation

/// Where a name in an answer leads: the page of a destination, or of a host.
public enum AssistantLink: Hashable, Sendable {
    case destination(String)
    case host(id: String, name: String)

    static let scheme = "ecpds-link"

    /// The address stored in the text, which the application opens itself (never the system).
    public var url: URL? {
        var parts = URLComponents()
        parts.scheme = Self.scheme
        switch self {
        case let .destination(name):
            parts.host = "destination"
            parts.path = "/" + name
        case let .host(id, name):
            parts.host = "host"
            parts.path = "/" + id
            parts.queryItems = [URLQueryItem(name: "name", value: name)]
        }
        return parts.url
    }

    public init?(url: URL) {
        guard url.scheme == Self.scheme, let parts = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        let value = String(parts.path.dropFirst())
        switch parts.host {
        case "destination" where !value.isEmpty:
            self = .destination(value)
        case "host" where !value.isEmpty && value.allSatisfy(\.isNumber):
            self = .host(id: value, name: parts.queryItems?.first { $0.name == "name" }?.value ?? "Host")
        default:
            return nil
        }
    }
}

/// The destination and host names the server returned during a conversation, so that the same names in an answer can
/// open their pages. Only names that really came back from the server are linked, never words guessed from the text.
/// The answer is split in words once and each word is looked up, so the cost does not depend on how many names are known.
public final class NameBook: @unchecked Sendable {
    /// The most names kept of each kind.
    public static let limit = 5000
    /// A name shorter than this is never linked: it would too often be an ordinary word.
    public static let minimumLength = 3

    private let lock = NSLock()
    private var destinations = Set<String>()
    private var hosts: [String: String] = [:]
    private var ambiguous = Set<String>()

    public init() {}

    public func reset() {
        lock.withLock {
            destinations = []
            hosts = [:]
            ambiguous = []
        }
    }

    public var counts: (destinations: Int, hosts: Int) { lock.withLock { (destinations.count, hosts.count) } }

    private static let destinationPattern = try! NSRegularExpression(
        pattern: #""destination"\s*:\s*"([A-Za-z0-9._-]{3,64})""#)
    private static let hostPattern = try! NSRegularExpression(
        pattern: #""hostId"\s*:\s*"?([0-9]{1,15})"?\s*,\s*"name"\s*:\s*("(?:[^"\\]|\\.){1,64}")"#)

    /// Reads the names out of what a tool returned. It works on the text, so a result that was cut short still counts.
    public func learn(from result: String) {
        let whole = NSRange(result.startIndex..., in: result)
        var foundDestinations: [String] = []
        for match in Self.destinationPattern.matches(in: result, range: whole) {
            if let range = Range(match.range(at: 1), in: result) { foundDestinations.append(String(result[range])) }
        }
        var foundHosts: [(String, String)] = []
        for match in Self.hostPattern.matches(in: result, range: whole) {
            guard let idRange = Range(match.range(at: 1), in: result), let nameRange = Range(match.range(at: 2), in: result),
                  let name = try? JSONDecoder().decode(String.self, from: Data(result[nameRange].utf8)) else { continue }
            let trimmed = name.trimmingCharacters(in: .whitespaces)
            if trimmed.count >= Self.minimumLength { foundHosts.append((trimmed, String(result[idRange]))) }
        }
        lock.withLock {
            for name in foundDestinations where destinations.count < Self.limit { destinations.insert(name) }
            for (name, id) in foundHosts {
                if let known = hosts[name] {
                    if known != id { ambiguous.insert(name) }
                } else if hosts.count < Self.limit {
                    hosts[name] = id
                }
            }
        }
    }

    private static func isNameCharacter(_ c: Character) -> Bool {
        c.isASCII && (c.isLetter || c.isNumber) || c == "." || c == "_" || c == "-"
    }

    private func target(for word: String, destinations: Set<String>, hosts: [String: String],
                        ambiguous: Set<String>) -> AssistantLink? {
        if destinations.contains(word) { return .destination(word) }
        if let id = hosts[word], !ambiguous.contains(word) { return .host(id: id, name: word) }
        return nil
    }

    /// The text with every known name made a link. Words must match whole and with the same capitals; what is already a
    /// link is left alone.
    public func link(_ text: AttributedString) -> AttributedString {
        let (destinations, hosts, ambiguous) = lock.withLock { (self.destinations, self.hosts, self.ambiguous) }
        guard !destinations.isEmpty || !hosts.isEmpty else { return text }
        let plain = String(text.characters)
        var result = text
        func apply(_ range: Range<String.Index>, _ link: AssistantLink) {
            guard let target = Range(range, in: result), let url = link.url,
                  !result[target].runs.contains(where: { $0.link != nil }) else { return }
            result[target].link = url
        }
        // Words made of letters, digits and . _ - : every destination, and the host names of that kind.
        var index = plain.startIndex
        while index < plain.endIndex {
            guard Self.isNameCharacter(plain[index]) else { index = plain.index(after: index); continue }
            var end = index
            while end < plain.endIndex, Self.isNameCharacter(plain[end]) { end = plain.index(after: end) }
            var wordEnd = end
            // A full stop that ends a sentence is not part of the name.
            while wordEnd > index, plain[plain.index(before: wordEnd)] == "." { wordEnd = plain.index(before: wordEnd) }
            let word = String(plain[index..<wordEnd])
            if word.count >= Self.minimumLength, let link = target(for: word, destinations: destinations, hosts: hosts,
                                                                    ambiguous: ambiguous) {
                apply(index..<wordEnd, link)
            }
            index = end
        }
        // Host names with spaces or other characters: searched as a whole, with a word boundary on each side.
        for (name, id) in hosts where !ambiguous.contains(name) && !name.allSatisfy(Self.isNameCharacter) {
            var from = plain.startIndex
            while let found = plain.range(of: name, range: from..<plain.endIndex) {
                let before = found.lowerBound > plain.startIndex ? plain[plain.index(before: found.lowerBound)] : nil
                let after = found.upperBound < plain.endIndex ? plain[found.upperBound] : nil
                if !(before?.isLetter ?? false) && !(before?.isNumber ?? false)
                    && !(after?.isLetter ?? false) && !(after?.isNumber ?? false) {
                    apply(found, .host(id: id, name: name))
                }
                from = found.upperBound
            }
        }
        return result
    }
}
