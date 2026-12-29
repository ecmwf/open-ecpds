import Foundation

/// How serious a destination status looks, in the groups the Monitor's destination page colours them.
public enum StatusTone: Sendable, Equatable {
    case running   // green
    case working   // blue: restarting, resending
    case waiting   // orange
    case problem   // red (including Sleeping: the pause between two retries)
    case quiet     // grey
}

/// The destination statuses as the Monitor shows them. The API gives the internal code (EXEC, STOP…); people read the
/// name (Running, Stopped…), with the colour the Monitor gives it. A code this app does not know is shown as the
/// server sent it, in grey, so a new status is never hidden or mislabelled.
public enum SchedulerStatus {
    /// Code, name: the same table as the Monitor's (StatusFactory.destinationMapping).
    public static let table: [(code: String, name: String)] = [
        ("INIT", "Initialized"), ("EXEC", "Running"), ("SCHE", "Waiting"), ("FAIL", "NoHosts"),
        ("INTR", "Interrupted"), ("WAIT", "Idle"), ("DONE", "Resending"), ("RETR", "Retrying"),
        ("RSTR", "Restarting"), ("STOP", "Stopped"), ("HOLD", "Failed"), ("IDLE", "Sleeping"),
    ]

    public static var codes: [String] { table.map(\.code) }

    public static func name(_ code: String) -> String {
        table.first { $0.code == code.uppercased() }?.name ?? code
    }

    public static func tone(_ code: String) -> StatusTone {
        switch code.uppercased() {
        case "EXEC": .running
        case "RSTR", "DONE": .working
        case "SCHE", "RETR", "INTR": .waiting
        case "INIT", "STOP", "FAIL", "HOLD", "IDLE": .problem
        default: .quiet
        }
    }

    /// What the Monitor writes: the name, followed by "-" and the user status when one is set ("Stopped-admin"). Like
    /// the Monitor, a waiting or idle destination that is disabled does not show it.
    public static func label(_ code: String, user: String?, active: Bool) -> String {
        let base = name(code)
        guard let user = user?.trimmingCharacters(in: .whitespacesAndNewlines), !user.isEmpty else { return base }
        let c = code.uppercased()
        return active || (c != "WAIT" && c != "SCHE") ? base + "-" + user : base
    }
}
