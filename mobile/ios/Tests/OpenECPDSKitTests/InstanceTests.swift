import Foundation
import Testing
@testable import OpenECPDSKit

@Suite struct InstanceTests {
    private func norm(_ text: String) -> String? { try? InstanceRules.normalizedAddress(text) }

    @Test func addressesAreCleaned() {
        #expect(norm("https://Monitor.Example.org") == "https://monitor.example.org")
        #expect(norm("monitor.example.org:8443/") == "https://monitor.example.org:8443")
        #expect(norm("https://192.168.0.253:8443") == "https://192.168.0.253:8443")
        #expect(norm("https://[::1]:8443") == "https://[::1]:8443")
    }

    @Test func unsafeAddressesAreRefused() {
        for bad in ["http://monitor.example.org", "https://user:pw@monitor.example.org", "https://monitor.example.org/ecpds",
                    "https://monitor.example.org?x=1", "https://monitor.example.org#top", "ftp://monitor.example.org",
                    "", "https://", "   "] {
            #expect(norm(bad) == nil, "\(bad)")
        }
    }

    @Test func namesAreChecked() throws {
        #expect(try InstanceRules.cleanedName("  Production ") == "Production")
        #expect(throws: InstanceError.self) { try InstanceRules.cleanedName("   ") }
        #expect(throws: InstanceError.self) { try InstanceRules.cleanedName(String(repeating: "x", count: 41)) }
        #expect(throws: InstanceError.self) { try InstanceRules.cleanedName("bad\u{0007}name") }
    }

    @Test func addUpdateSelectRemove() throws {
        var book = InstanceBook()
        let a = try book.add(name: "Production", address: "https://ecpds.example.org")
        let b = try book.add(name: "Test", address: "https://192.168.0.253:8443")
        #expect(book.active?.id == b.id, "a new instance becomes active")
        book.select(a.id)
        #expect(book.active?.id == a.id)
        try book.update(b.id, name: "Test 2", address: "https://192.168.0.254:8443")
        #expect(book.instances[1].name == "Test 2" && book.instances[1].address == "https://192.168.0.254:8443")
        #expect(throws: InstanceError.self) { try book.update(b.id, name: "Test 2", address: "https://ecpds.example.org") }
        #expect(throws: InstanceError.self) { try book.add(name: "Dup", address: "HTTPS://192.168.0.254:8443") }
        #expect(book.remove(a.id)?.id == a.id)
        #expect(book.active?.id == b.id, "removing the active instance moves to the next")
        #expect(book.remove(UUID()) == nil)
        book.remove(b.id)
        #expect(book.active == nil && book.instances.isEmpty)
    }

    @Test func maximumIsRespected() throws {
        var book = InstanceBook()
        for i in 0..<InstanceRules.maximum { try book.add(name: "I\(i)", address: "https://h\(i).example.org") }
        #expect(throws: InstanceError.self) { try book.add(name: "Extra", address: "https://extra.example.org") }
    }

    @Test func savedAndLoaded() throws {
        let defaults = try #require(UserDefaults(suiteName: "kit-test-\(UUID().uuidString)"))
        var book = InstanceBook()
        try book.add(name: "A", address: "https://a.example.org")
        book.save(to: defaults)
        #expect(InstanceBook.load(from: defaults) == book)
        #expect(InstanceBook.load(from: UserDefaults(suiteName: "kit-empty-\(UUID().uuidString)")!).instances.isEmpty)
    }
}
