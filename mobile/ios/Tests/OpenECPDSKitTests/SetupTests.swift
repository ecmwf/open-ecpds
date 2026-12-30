import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("Setup") struct SetupTests {
    static let destination = """
    {"destination":"DEST1","dataUser":"usr1","country":"DE","enabled":true,"schedulerStatus":"WAIT","userStatus":null,
     "comment":"Main feed","type":3,
     "settings":{"onHostFailure":1,"ifTargetExists":0,"maxConnections":4,"retryCount":-1,"retryFrequency":60000,
       "maxStart":3,"startFrequency":300000,"keepInSpool":1,"resetFrequency":3600000,"maxRequeue":2,"maxPending":1000,
       "transferRate":0,"maxInactivity":900000,"maxFileSize":-1,"stopIfDirty":false,"forceProxy":false,"monitored":true,
       "backup":false,"groupByDate":true,"acquisition":false,"dateFormat":"yyyyMMdd","filter":"f1","transferGroup":"grp",
       "sourceHostId":0,"meaning":"Codes as stored"},
     "notifications":{"onUpdate":false,"onStart":false,"onEnd":true,"onError":true},
     "lastUpdate":"2026-12-01T10:00:00Z","options":{"b.key":"2","a.key":"1","secret":"********"},
     "optionsNote":"hidden","script":"function f() {\\n  return 1;\\n}","observedAt":"2026-12-30T10:00:00Z","build":"8.6.0"}
    """

    static let hosts = """
    {"destination":"DEST1","hosts":[
     {"role":"delivery","priority":1,"hostId":12,"name":"main","type":"Dissemination","enabled":true,"propertiesReadable":true,
      "address":"ftp.example.org","login":"user","directory":"/in","maxConnections":2,"retryCount":3,"retryFrequency":30000,
      "connectionCheck":{"enabled":true,"frequency":60,"fileName":""},
      "notifications":{"onceOnly":false,"onError":true,"onSuccess":false},"acquisitionFrequencySeconds":null,
      "filter":null,"transferGroup":"grp","network":"Internet","comment":null,"options":{"port":"22"},"script":null},
     {"role":"delivery","priority":2,"hostId":13,"name":"closed","type":"Dissemination","enabled":false,"propertiesReadable":false}
    ],"note":"x","observedAt":"2026-12-30T10:00:00Z"}
    """

    @Test func decodesTheDestinationProperties() throws {
        let setup = try JSONDecoder().decode(DestinationSetup.self, from: Data(Self.destination.utf8))
        #expect(setup.destination == "DEST1" && setup.dataUser == "usr1" && setup.enabled == true)
        #expect(setup.settings?.maxConnections == 4 && setup.settings?.retryCount == -1 && setup.settings?.groupByDate == true)
        #expect(setup.notifications?.onEnd == true && setup.notifications?.onUpdate == false)
        #expect(setup.script?.contains("return 1") == true)
        #expect(SetupLabels.sortedOptions(setup.options).map(\.name) == ["a.key", "b.key", "secret"])
        #expect(setup.options?["secret"] == "********", "a hidden value stays hidden")
    }

    @Test func decodesTheHostsAndAHostThatCannotBeOpened() throws {
        let list = try JSONDecoder().decode(DestinationHostSetups.self, from: Data(Self.hosts.utf8))
        #expect(list.hosts.count == 2 && list.hosts[0].readable && !list.hosts[1].readable)
        #expect(list.hosts[0].address == "ftp.example.org" && list.hosts[0].connectionCheck?.frequency == 60)
        #expect(list.hosts[1].address == nil && list.hosts[1].login == nil, "nothing is guessed for a host the user cannot open")
        #expect(Set(list.hosts.map(\.id)).count == 2)
    }

    @Test func aMissingFieldIsNotAnError() throws {
        let setup = try JSONDecoder().decode(DestinationSetup.self, from: Data("{\"destination\":\"X\"}".utf8))
        #expect(setup.settings == nil && setup.options == nil && setup.script == nil)
    }

    @Test func codesAndDurationsAreReadable() {
        #expect(SetupLabels.onHostFailure(0) == "Next and stay" && SetupLabels.onHostFailure(1) == "Next and retry")
        #expect(SetupLabels.ifTargetExists(1) == "Resume" && SetupLabels.deleteFromSpool(0) == "On expiration")
        #expect(SetupLabels.onHostFailure(9) == "Code 9" && SetupLabels.onHostFailure(nil) == nil)
        #expect(SetupLabels.milliseconds(60_000) == "1 min" && SetupLabels.milliseconds(45_000) == "45 s")
        #expect(SetupLabels.milliseconds(3_600_000) == "1 h" && SetupLabels.milliseconds(90_000) == "1.5 min")
        #expect(SetupLabels.milliseconds(500) == "500 ms" && SetupLabels.milliseconds(0) == "0")
        #expect(SetupLabels.milliseconds(-1) == "Off" && SetupLabels.milliseconds(nil) == nil)
        #expect(SetupLabels.seconds(60) == "1 min" && SetupLabels.seconds(-1) == "Off")
        #expect(SetupLabels.limit(-1) == "Off" && SetupLabels.limit(5) == "5")
        #expect(SetupLabels.yesNo(true) == "Yes" && SetupLabels.yesNo(nil) == nil)
    }

    @Test func theRoutesAreEncoded() {
        #expect(APIPaths.setup(of: "DEST1") == "/api/operations/v1/destinations/DEST1/properties")
        #expect(APIPaths.hostSetups(of: "A/B") == "/api/operations/v1/destinations/A%2FB/host-properties")
    }

    @Test func oneHostRouteAcceptsOnlyNumbers() {
        #expect(APIPaths.hostSetting(of: "12") == "/api/operations/v1/hosts/12")
        for bad in ["", "0", "012", "1/2", "abc", "-1", "1.5", "1234567890123456", "١٢"] {
            #expect(APIPaths.hostSetting(of: bad) == nil, "\(bad)")
        }
    }

    @Test func oneHostAnswerDecodesLikeAHostOfADestination() throws {
        let json = """
        {"hostId":12,"name":"main","type":"Dissemination","enabled":true,"propertiesReadable":true,
         "address":"ftp.example.org","login":"user","directory":"/in","maxConnections":2,
         "connectionCheck":{"enabled":true,"frequency":60,"fileName":""},"options":{"password":"********"},
         "script":null,"transferMethod":"sftp","destinations":4,"note":"x","observedAt":"2026-12-30T10:00:00Z"}
        """
        let host = try JSONDecoder().decode(DestinationHostSetups.Host.self, from: Data(json.utf8))
        #expect(host.hostId == 12 && host.readable && host.login == "user" && host.role == nil)
        #expect(SetupLabels.sortedOptions(host.options).first?.value == "********")
    }

    @Test func theAssistantCanAskForOneHost() throws {
        let path = try ToolCatalogue.path(forTool: "ecpds_get_host_settings", input: ["host": 12])
        #expect(path == "/api/operations/v1/hosts/12")
        #expect(throws: ToolError.self) { _ = try ToolCatalogue.path(forTool: "ecpds_get_host_settings", input: ["host": 0]) }
        #expect(throws: ToolError.self) { _ = try ToolCatalogue.path(forTool: "ecpds_get_host_settings", input: [:]) }
    }

    @Test func theHelpRouteTakesOnlyOptionNames() {
        #expect(APIPaths.optionHelp(of: "acquisition.fileage") == "/api/operations/v1/option-help/acquisition.fileage")
        #expect(APIPaths.optionHelp(of: "http.multipartMode") != nil)
        for bad in ["", "1abc", "a/b", "a b", "../x", "a?x=1", "a%2Fb", String(repeating: "a", count: 101)] {
            #expect(APIPaths.optionHelp(of: bad) == nil, "\(bad)")
        }
    }

    @Test func theHelpAnswerDecodes() throws {
        let json = #"{"option":"acquisition.fileage","help":"Select files by age.","group":"acquisition","groupNote":"Fine tune the acquisition.","observedAt":"x"}"#
        let help = try JSONDecoder().decode(OptionHelp.self, from: Data(json.utf8))
        #expect(help.help == "Select files by age." && help.group == "acquisition")
        let bare = try JSONDecoder().decode(OptionHelp.self, from: Data(#"{"option":"x"}"#.utf8))
        #expect(bare.help == nil && bare.groupNote == nil)
    }

    @Test func theAssistantCanAskWhatAnOptionMeans() throws {
        let path = try ToolCatalogue.path(forTool: "ecpds_get_option_help", input: ["option": "acquisition.fileage"])
        #expect(path == "/api/operations/v1/option-help/acquisition.fileage")
        #expect(throws: ToolError.self) { _ = try ToolCatalogue.path(forTool: "ecpds_get_option_help", input: [:]) }
    }
}
