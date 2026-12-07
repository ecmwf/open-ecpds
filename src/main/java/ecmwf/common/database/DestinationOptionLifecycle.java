package ecmwf.common.database;

import java.sql.SQLException;
import java.util.Map;

/** Synchronizes parsed destination Options with admission state in the entity's own transaction. */
final class DestinationOptionLifecycle implements Broker.Lifecycle {
    private final ScriptFile scripts;

    DestinationOptionLifecycle(final ScriptFile scripts) {
        this.scripts = scripts;
    }

    @Override
    public boolean accepts(final DataBaseObject object) {
        return object instanceof Destination;
    }

    @Override
    public void beforeUpdate(final DataBaseObject object, final Broker.QueryTransaction transaction)
            throws SQLException {
        if (object instanceof final Destination destination) {
            synchronize(destination, transaction);
        }
    }

    @Override
    public void afterInsert(final DataBaseObject object, final Broker.QueryTransaction transaction)
            throws SQLException {
        if (object instanceof final Destination destination) {
            // The installation trigger creates a fresh disabled ownership row before this callback.
            synchronize(destination, transaction);
        }
    }

    @Override
    public void beforeDelete(final DataBaseObject object, final Broker.QueryTransaction transaction)
            throws SQLException {
        if (object instanceof final Destination destination) {
            lock(destination, transaction);
        }
    }

    @Override
    public boolean afterRollback(final DataBaseObject object, final Broker.QueryTransaction transaction)
            throws SQLException {
        if (object instanceof final Destination destination) {
            try (var query = scripts.prepare(transaction, "ECpdsBase", "gribDestinationGetOptions",
                    Map.of("destination", destination.getName())); var rows = query.executeQuery()) {
                if (rows.next()) {
                    final var data = rows.getString(1);
                    final boolean changed = !java.util.Objects.equals(destination.getData(), data);
                    destination.setData(data);
                    return changed;
                }
            } catch (final java.io.IOException failure) {
                throw new SQLException("Cannot restore destination Options after rollback", failure);
            }
        }
        return false;
    }

    private boolean lock(final Destination destination, final Broker.QueryTransaction transaction) throws SQLException {
        try (var query = scripts.prepare(transaction, "ECpdsBase", "gribActivationLock",
                Map.of("destination", destination.getName())); var rows = query.executeQuery()) {
            if (!rows.next()) {
                throw new SQLException("Destination admission state not found: " + destination.getName());
            }
            return rows.getBoolean(1);
        } catch (final java.io.IOException failure) {
            throw new SQLException("Cannot load destination admission lock", failure);
        }
    }

    private void synchronize(final Destination destination, final Broker.QueryTransaction transaction)
            throws SQLException {
        final boolean enabled = destination.getGribIndex();
        if (lock(destination, transaction) != enabled) {
            try (var query = scripts.prepare(transaction, "ECpdsBase", "gribDestinationSetEnabled",
                    Map.of("destination", destination.getName(), "enabled", enabled ? 1 : 0))) {
                if (query.executeUpdate() != 1) {
                    throw new SQLException("Destination admission state disappeared");
                }
            } catch (final java.io.IOException failure) {
                throw new SQLException("Cannot load destination admission update", failure);
            }
        }
    }
}
