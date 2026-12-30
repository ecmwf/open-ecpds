import Foundation

/// How the destination list is fetched: pages of 100 (the most the server's list route accepts for a phone), one after
/// the other until the list is complete, so that no scrolling is needed to see every destination.
public enum DestinationPaging {
    public static let pageSize = 100
    /// The most destinations loaded; a site that has more says so in the footer.
    public static let maxDestinations = 5000
}

/// The destinations known after a page has arrived.
public struct DestinationProgress: Sendable, Equatable {
    public let rows: [DestinationRow]
    /// How many destinations match, as the server counts them.
    public let total: Int
    /// True for the last step.
    public let finished: Bool
    /// True when the limit was reached and the server had more.
    public let truncated: Bool
}

extension TokenSession {
    /// Every destination of a filter, page by page: one value after each page, so a screen can show the first ones at
    /// once and add the others as they arrive. The last value has `finished` set. Cancelling the consumer stops it.
    public func destinationPages(filter: DestinationFilter,
                                 maxDestinations: Int = DestinationPaging.maxDestinations)
        -> AsyncThrowingStream<DestinationProgress, Error> {
        AsyncThrowingStream { continuation in
            let work = Task {
                do {
                    var all: [DestinationRow] = []
                    var known = Set<String>()
                    var cursor: String?
                    var total = 0
                    while all.count < maxDestinations {
                        try Task.checkCancellation()
                        let page = try await self.load(
                            APIPaths.destinations(filter: filter, limit: DestinationPaging.pageSize, cursor: cursor),
                            as: DestinationPage.self)
                        for row in page.destinations where known.insert(row.id).inserted { all.append(row) }
                        total = page.total
                        // A server that says there is more but sends none, or no way on, cannot loop forever.
                        guard page.truncated, let next = page.nextCursor, !next.isEmpty, next != cursor,
                              !page.destinations.isEmpty else {
                            continuation.yield(DestinationProgress(rows: all, total: total, finished: true, truncated: false))
                            continuation.finish()
                            return
                        }
                        continuation.yield(DestinationProgress(rows: all, total: total, finished: false, truncated: false))
                        cursor = next
                    }
                    continuation.yield(DestinationProgress(rows: all, total: total, finished: true, truncated: true))
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in work.cancel() }
        }
    }
}
