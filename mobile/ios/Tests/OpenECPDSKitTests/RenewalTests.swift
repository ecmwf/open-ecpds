import Foundation
import Testing
@testable import OpenECPDSKit

@Suite struct RenewalTests {
    private func credentials(issued: Double, ends: Double, now: Date) -> Credentials {
        Credentials(token: "t", issuedAt: now.addingTimeInterval(issued), expiresAt: now.addingTimeInterval(ends))
    }

    @Test func policy() {
        let now = Date()
        #expect(!RenewalPolicy.shouldRenew(credentials(issued: 0, ends: 100, now: now), now: now), "fresh")
        #expect(!RenewalPolicy.shouldRenew(credentials(issued: -50, ends: 50, now: now), now: now), "half way")
        #expect(RenewalPolicy.shouldRenew(credentials(issued: -80, ends: 20, now: now), now: now), "last quarter")
        #expect(RenewalPolicy.shouldRenew(credentials(issued: -75, ends: 25, now: now), now: now), "exactly a quarter")
        #expect(!RenewalPolicy.shouldRenew(credentials(issued: -100, ends: -1, now: now), now: now), "expired")
        #expect(!RenewalPolicy.shouldRenew(credentials(issued: 10, ends: 5, now: now), now: now), "nonsense lifetime")
    }

    @Test func isoDates() {
        #expect(ISODate.parse("2027-02-27T09:30:10.123456Z") != nil)
        #expect(ISODate.parse("2027-02-27T09:30:10Z") != nil)
        #expect(ISODate.parse("nonsense") == nil)
    }
}
