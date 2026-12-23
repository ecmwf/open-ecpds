/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */

package ecmwf.common.database;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * This class implements the Broker interface. It uses the Hibernate framework
 * to interact with a database.
 *
 * The class defines some private fields and constants, including a Hibernate
 * session, a cache, and a MariaDB connection. It also has some methods that
 * deal with the MariaDB connection, such as getMariadbConnection and
 * setReadOnly.
 *
 * The class implements the methods clearCache and executeQuery from the Broker
 * interface. clearCache clears the cache used by the Hibernate session, while
 * executeQuery executes a given SQL query and returns a ResultSet.
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.Serializable;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTransactionRollbackException;
import java.sql.Statement;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Cache;
import org.hibernate.HibernateException;
import org.hibernate.LockMode;
import org.hibernate.ScrollMode;
import org.hibernate.ScrollableResults;
import org.hibernate.Session;
import org.hibernate.StaleObjectStateException;
import org.hibernate.TransactionException;
import org.hibernate.dialect.lock.OptimisticEntityLockException;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.mapping.PersistentClass;
import org.hibernate.metamodel.MappingMetamodel;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.query.NativeQuery;
import org.hibernate.query.Query;

import ecmwf.common.technical.CloseableIterator;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ResourceTracker;
import ecmwf.common.security.LocalPassword;
import ecmwf.common.security.S3SigningSecret;
import jakarta.persistence.criteria.CriteriaQuery;

/**
 * The Class BrokerHibernate.
 */
final class BrokerHibernate implements Broker {

    private enum RevisionRefresh {
        UNCHANGED, MERGED, CONFLICT
    }

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(BrokerHibernate.class);

    /** The Constant TRACKER. */
    private static final ResourceTracker TRACKER = new ResourceTracker(BrokerHibernate.class);

    /** The Constant FETCH_SIZE. */
    private static final int FETCH_SIZE = Cnf.at("DataBase", "fetchSize", 500);

    /**
     * The time in seconds a query may run when its script gives no #timeout (every bound script: all the heavy Monitor
     * pages). When it is exceeded the query is stopped and the page shows that it took too long.
     */
    private static final int DEFAULT_QUERY_TIMEOUT = Cnf.at("DataBase", "defaultQueryTimeout", 10);

    /** The Constant ENABLE_STREAMING_FETCH. */
    private static final boolean ENABLE_STREAMING_FETCH = Cnf.at("DataBase", "enableStreamingFetch", true);

    /** The Constant SET_AUTO_COMMIT. */
    private static final boolean SET_AUTO_COMMIT = Cnf.at("DataBase", "setAutoCommit", false);

    /** The Constant SET_READ_ONLY. */
    private static final boolean SET_READ_ONLY = Cnf.at("DataBase", "setReadOnly", false);

    /** The Constant RETRY_TRANSACTION_COUNT. */
    private static final int RETRY_TRANSACTION_COUNT = Cnf.at("DataBase", "retryTransactionCount", 2);

    /** The Constant RETRY_TRANSACTION_DELAY. */
    private static final long RETRY_TRANSACTION_DELAY = Cnf.at("DataBase", "retryTransactionDelay", 1000);

    /** The Constant DEBUG_CACHE. */
    private static final boolean DEBUG_CACHE = Cnf.at("DataBase", "debugCache", false);

    /** The Constant DEBUG_POOL. */
    private static final boolean DEBUG_POOL = Cnf.at("DataBase", "debugPool", false);

    /** The Constant DEBUG_FREQUENCY. */
    private static final int DEBUG_FREQUENCY = Cnf.at("DataBase", "debugFrequency", 10_000);

    /** The Constant activities. */
    private static final Map<String, NodeActivity> activities = new ConcurrentHashMap<>();

    /** The closed flag. */
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /** The released flag. */
    private final AtomicBoolean released = new AtomicBoolean(false);

    /** The session. */
    private final Session session;
    private final java.util.Set<DataBaseObject> rollbackCandidates = java.util.Collections
            .newSetFromMap(new java.util.IdentityHashMap<>());

    /** The Hibernate cache. */
    private final Cache cache;

    /** The generic jdbc connection wrapper. */
    private final GenericJdbcConnectionWrapper.GenericJdbcConnection genericConnection;

    /**
     * The ExecuteOperation.
     */
    private enum ExecuteOperation {
        /** The save. */
        SAVE,
        /** The update. */
        UPDATE,
        /** The delete. */
        DELETE
    }

    /**
     * This code is creating an instance of the BrokerHibernate class, which has a constructor that initializes some
     * fields. It first obtains a SessionFactory from the HibernateSessionFactory class and uses it to open a new
     * session with sessionFactory.openSession(). It also gets a reference to the cache associated with the session
     * using sessionFactory.getCache(). Finally, it calls the getMariadbConnection() method to obtain a reference to a
     * MariaDB connection, which is assigned to the mariadbConnection field. Note that if the JDBC driver being used is
     * not MariaDB, then mariadbConnection will be null.
     *
     * @throws BrokerException
     *             Signals that a broker exception has occurred.
     */
    BrokerHibernate() throws BrokerException {
        this(HibernateSessionFactory.getSessionFactory());
    }

    BrokerHibernate(final org.hibernate.SessionFactory sessionFactory) throws BrokerException {
        this(sessionFactory, null);
    }

    BrokerHibernate(final org.hibernate.SessionFactory sessionFactory, final Broker.Lifecycle lifecycle)
            throws BrokerException {
        if (sessionFactory == null) {
            throw new BrokerException("Hibernate session initialization failed");
        }
        if (lifecycle != null) {
            installLifecycle(sessionFactory, lifecycle);
        }
        session = sessionFactory.openSession();
        genericConnection = GenericJdbcConnectionWrapper.wrap(session);
        cache = sessionFactory.getCache();
        TRACKER.onOpen();
    }

    private static synchronized void installLifecycle(final org.hibernate.SessionFactory factory,
            final Broker.Lifecycle lifecycle) {
        final var registry = factory.unwrap(SessionFactoryImplementor.class).getServiceRegistry()
                .getService(org.hibernate.event.service.spi.EventListenerRegistry.class);
        for (final var existing : registry.getEventListenerGroup(org.hibernate.event.spi.EventType.PRE_UPDATE)
                .listeners()) {
            if (existing instanceof final EntityLifecycle listener) {
                listener.lifecycle = lifecycle;
                return;
            }
        }
        final var listener = new EntityLifecycle(lifecycle);
        registry.appendListeners(org.hibernate.event.spi.EventType.PRE_UPDATE, listener);
        registry.appendListeners(org.hibernate.event.spi.EventType.POST_INSERT, listener);
        registry.appendListeners(org.hibernate.event.spi.EventType.PRE_DELETE, listener);
    }

    private void restoreAfterRollback(final Throwable failure) {
        final var registry = session.getSessionFactory().unwrap(SessionFactoryImplementor.class).getServiceRegistry()
                .getService(org.hibernate.event.service.spi.EventListenerRegistry.class);
        for (final var existing : registry.getEventListenerGroup(org.hibernate.event.spi.EventType.PRE_UPDATE)
                .listeners()) {
            if (existing instanceof final EntityLifecycle listener) {
                final var objects = new java.util.ArrayList<>(rollbackCandidates);
                if (session instanceof final SessionImplementor current) {
                    for (final var entity : current.getPersistenceContextInternal().getEntitiesByKey().values()) {
                        if (entity instanceof final DataBaseObject object) {
                            objects.add(object);
                        }
                    }
                }
                try {
                    for (final var object : objects) {
                        listener.invoke(object, session.unwrap(SessionImplementor.class), (entity, transaction) -> {
                            if (listener.lifecycle.afterRollback(entity, transaction)) {
                                // Retrying a caller's now-restored entity could silently persist the wrong Options.
                                failure.addSuppressed(new Broker.RestoredAfterRollback());
                            }
                        });
                    }
                } catch (final RuntimeException restoration) {
                    failure.addSuppressed(restoration);
                }
                return;
            }
        }
    }

    private static final class EntityLifecycle implements org.hibernate.event.spi.PreUpdateEventListener,
            org.hibernate.event.spi.PostInsertEventListener, org.hibernate.event.spi.PreDeleteEventListener {
        private volatile Broker.Lifecycle lifecycle;

        EntityLifecycle(final Broker.Lifecycle lifecycle) {
            this.lifecycle = lifecycle;
        }

        @FunctionalInterface
        private interface Callback {
            void run(DataBaseObject object, Broker.QueryTransaction transaction) throws SQLException;
        }

        private void invoke(final Object entity,
                final org.hibernate.engine.spi.SharedSessionContractImplementor current, final Callback callback) {
            if (entity instanceof final DataBaseObject object && lifecycle.accepts(object)) {
                current.doWork(connection -> callback.run(object,
                        (sql, parameters, timeout) -> preparedQuery(connection, sql, parameters, timeout)));
            }
        }

        @Override
        public boolean onPreUpdate(final org.hibernate.event.spi.PreUpdateEvent event) {
            invoke(event.getEntity(), event.getSession(), lifecycle::beforeUpdate);
            return false;
        }

        @Override
        public void onPostInsert(final org.hibernate.event.spi.PostInsertEvent event) {
            if (event.getEntity() instanceof final DataBaseObject object && lifecycle.accepts(object)) {
                // AFTER INSERT triggers must have executed even when Hibernate batches assigned-key inserts.
                event.getSession().getJdbcCoordinator().executeBatch();
            }
            invoke(event.getEntity(), event.getSession(), lifecycle::afterInsert);
        }

        @Override
        public boolean onPreDelete(final org.hibernate.event.spi.PreDeleteEvent event) {
            invoke(event.getEntity(), event.getSession(), lifecycle::beforeDelete);
            return false;
        }

        @Override
        public boolean requiresPostCommitHandling(final org.hibernate.persister.entity.EntityPersister persister) {
            return false;
        }
    }

    @Override
    public <T> T transaction(final Broker.TransactionWork<T> work) {
        setReadOnly(false);
        session.setDefaultReadOnly(false);
        final var transaction = session.beginTransaction();
        try {
            final var result = session.doReturningWork(
                    connection -> causalWork(connection, current -> work.run(new TransactionAccess(current))));
            transaction.commit();
            return result;
        } catch (final RuntimeException | Error failure) {
            if (transaction.isActive()) {
                try {
                    transaction.rollback();
                } catch (final RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            restoreAfterRollback(failure);
            throw failure;
        } finally {
            rollbackCandidates.clear();
            session.clear();
        }
    }

    private final class TransactionAccess implements Broker.Transaction {
        private final Connection connection;

        private TransactionAccess(final Connection connection) {
            this.connection = connection;
        }

        @Override
        public Broker.PreparedQuery prepare(final String sql, final Object[] parameters, final int timeout)
                throws SQLException {
            return preparedQuery(connection, sql, parameters, timeout);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends DataBaseObject> T get(final T object) {
            final var previousCacheMode = session.getCacheMode();
            try {
                session.setCacheMode(org.hibernate.CacheMode.IGNORE);
                final var result = (T) session.find(object.getClass(), getObjectIdentifier(object, session),
                        java.util.Map.of("jakarta.persistence.cache.retrieveMode",
                                jakarta.persistence.CacheRetrieveMode.BYPASS, "jakarta.persistence.cache.storeMode",
                                jakarta.persistence.CacheStoreMode.BYPASS));
                if (result != null) {
                    rollbackCandidates.add(result);
                }
                return result;
            } finally {
                session.setCacheMode(previousCacheMode);
            }
        }

        @Override
        public <T extends DataBaseObject> T merge(final T object) {
            rollbackCandidates.add(object);
            return session.merge(object);
        }

        @Override
        public void persist(final DataBaseObject object) {
            rollbackCandidates.add(object);
            session.persist(object);
        }

        @Override
        public void remove(final DataBaseObject object) {
            session.remove(object);
        }

        @Override
        public void flush() {
            session.flush();
        }

        @Override
        public void refresh(final DataBaseObject object) {
            session.refresh(object);
        }

        @Override
        public boolean samePersistentState(final DataBaseObject left, final DataBaseObject right) {
            return BrokerHibernate.this.samePersistentState(left, right);
        }

        @Override
        public boolean supportsTransferRevisionFencing() {
            return TransferNotificationRevisionType.isMapped(session);
        }
    }

    private static Broker.PreparedQuery preparedQuery(final Connection connection, final String sql,
            final Object[] parameters, final int timeout) throws SQLException {
        final var statement = prepareStatement(connection, sql, parameters, timeout);
        return new Broker.PreparedQuery() {
            @Override
            public ResultSet executeQuery() throws SQLException {
                return statement.executeQuery();
            }

            @Override
            public int executeUpdate() throws SQLException {
                return statement.executeUpdate();
            }

            @Override
            public int[] executeBatch(final List<Object[]> parameters) throws SQLException {
                for (final var row : parameters) {
                    statement.clearParameters();
                    for (var i = 0; i < row.length; i++) {
                        bindJdbc(statement, i + 1, row[i]);
                    }
                    statement.addBatch();
                }
                return statement.executeBatch();
            }

            @Override
            public void close() throws SQLException {
                statement.close();
            }
        };
    }

    @FunctionalInterface
    private interface ConnectionWork<T> {
        T run(Connection connection) throws SQLException;
    }

    private static PreparedStatement prepareStatement(final Connection connection, final String sql,
            final Object... parameters) throws SQLException {
        return prepareStatement(connection, sql, parameters, 5);
    }

    private static PreparedStatement prepareStatement(final Connection connection, final String sql,
            final Object[] parameters, final int timeout) throws SQLException {
        final var statement = connection.prepareStatement(sql);
        try {
            statement.setQueryTimeout(timeout < 0 ? DEFAULT_QUERY_TIMEOUT : timeout);
            for (var i = 0; i < parameters.length; i++) {
                bindJdbc(statement, i + 1, parameters[i]);
            }

            return statement;
        } catch (final SQLException failure) {
            statement.close();
            throw failure;
        }
    }

    private static void bindJdbc(final PreparedStatement statement, final int position, final Object value)
            throws SQLException {
        if (value instanceof SQLBindings.TypedNull typed) {
            statement.setNull(position, typed.jdbcType());
        } else {
            statement.setObject(position, value);
        }
    }

    private static <T> T causalWork(final Connection connection, final ConnectionWork<T> work) throws SQLException {
        Integer previous = null;
        try (final var query = prepareStatement(connection, "SHOW SESSION VARIABLES LIKE 'wsrep_sync_wait'");
                final var rows = query.executeQuery()) {
            if (rows.next()) {
                previous = rows.getInt(2);
            }
        }
        if (previous != null) {
            try (final var query = prepareStatement(connection, "SET SESSION wsrep_sync_wait=?", previous | 13)) {
                query.execute();
            }
        }
        try {
            return work.run(connection);
        } finally {
            if (previous != null) {
                try (final var query = prepareStatement(connection, "SET SESSION wsrep_sync_wait=?", previous)) {
                    query.execute();
                }
            }
        }
    }

    /**
     * This method is used to get the identifier of a given object in Hibernate. It takes two parameters - the object
     * and a Hibernate Session.
     *
     * If the object is a Hibernate proxy, it returns the identifier of the underlying persistent object. If not, it
     * checks whether the Session's Metamodel is an instance of MetamodelImplementor (for Hibernate version 5) and the
     * Session is an instance of SessionImplementor. If so, it obtains the entity persister for the object's class name
     * and gets its identifier using the sessionImplementor. If none of these conditions are met, it throws a
     * HibernateException.
     *
     * The return value is a Serializable object representing the identifier of the given object. *
     *
     * @param object
     *            the object
     * @param session
     *            the session
     *
     * @return the object identifier
     *
     * @throws HibernateException
     *             the hibernate exception
     */
    private static Object getObjectIdentifier(final Object object, final Session session) {
        if (object instanceof final HibernateProxy proxy) {
            return proxy.getHibernateLazyInitializer().getIdentifier();
        }
        if (session.getEntityManagerFactory().getMetamodel() instanceof final MappingMetamodel implementor
                && session instanceof final SessionImplementor sessionImplementor) {
            return implementor.getEntityDescriptor(object.getClass().getName()).getIdentifier(object,
                    sessionImplementor);
        } else {
            throw new HibernateException("Getting object identifier");
        }
    }

    /**
     * This method is setting the read-only mode and auto-commit mode of a MariaDB database connection. In
     * load-balancing or replication mode, this allow spreading the connections across the nodes.It first checks if a
     * MariaDB jdbc Connection object is available and then sets the read-only and auto-commit mode using the
     * setReadOnly() and setAutoCommit() methods, respectively. If the DEBUG_POOL flag is set, it also updates a
     * NodeActivity object with the current read/write activity of the connection. If there is any SQLException during
     * the process, it logs an error message with the read-only mode value.
     *
     * @param read
     *            the new read only
     */
    private void setReadOnly(final boolean read) {
        if (genericConnection == null) {
            return;
        }
        try {
            if (SET_READ_ONLY) {
                genericConnection.setReadOnly(read);
            }
            if (SET_AUTO_COMMIT && !read) {
                genericConnection.setAutoCommit(true);
            }
        } catch (final SQLException e) {
            _log.error("setReadOnly/setAutoCommit: read={}", read, e);
        }
        if (DEBUG_POOL && _log.isDebugEnabled()) {
            final var hostInfo = genericConnection.getHostInfoString();
            activities.computeIfAbsent(hostInfo, NodeActivity::new).update(read);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Remove objects from the the Hibernate second level cache regions of the specified Class with the specified
     * primary keys or all objects if no primary keys are specified.
     */
    @Override
    public <T extends DataBaseObject> void clearCache(final Class<T> mappedClass, final List<Object> primaryKeys) {
        final var mapping = session.getSessionFactory().unwrap(SessionFactoryImplementor.class).getMappingMetamodel()
                .getEntityDescriptor(mappedClass);
        clearCache(mappedClass, mapping.getIdentifierType().getReturnedClass(), primaryKeys);
    }

    /**
     * {@inheritDoc}
     *
     * Remove objects from the the Hibernate second level cache regions of the specified table name with the specified
     * primary keys or all objects if no primary keys are specified.
     */
    @Override
    public void clearCache(final String tableName, final String columnName, final List<Object> primaryKeys) {
        final PersistentClass persistentClass;
        try {
            persistentClass = HibernateSessionFactory.getPersistenClass(tableName);
        } catch (final HibernateException e) {
            // Table is not a Hibernate-mapped entity — no second-level cache to clear.
            return;
        }
        final var columns = persistentClass.getTable().getPrimaryKey().getColumns();
        if (columns.size() == 1 && columns.get(0).getName().equals(columnName)) {
            clearCache(persistentClass, primaryKeys);
        }
    }

    /**
     * Remove objects from the the Hibernate second level cache regions of the specified table name with the specified
     * primary keys or all objects if no primary keys are specified.
     *
     * @param persistentClass
     *            the persistent class
     * @param primaryKeys
     *            the primary keys
     */
    private void clearCache(final PersistentClass persistentClass, final List<Object> primaryKeys) {
        clearCache(persistentClass.getMappedClass(), persistentClass.getIdentifier().getType().getReturnedClass(),
                primaryKeys);
    }

    private void clearCache(final Class<?> mappedClass, final Class<?> hibernateClass, final List<Object> primaryKeys) {
        if (primaryKeys == null || primaryKeys.isEmpty()) {
            cache.evict(mappedClass);
            if (DEBUG_CACHE) {
                _log.debug("Cache {} cleared for all entities", mappedClass.getName());
            }
        } else {
            for (final var primaryKey : primaryKeys) {
                if (primaryKey instanceof final Serializable serializableKey) {
                    final var hibernateKey = convert(serializableKey, hibernateClass);
                    if (cache.contains(mappedClass, hibernateKey)) {
                        cache.evict(mappedClass, hibernateKey);
                        if (DEBUG_CACHE) {
                            _log.debug("Cache {} cleared for entity {}", mappedClass, hibernateKey);
                        }
                    }
                }
            }
        }
    }

    /**
     * Convert from the JDBC type to the Hibernate type.
     *
     * @param value
     *            the value
     * @param toClass
     *            the to class
     *
     * @return the value converted in the requested class
     */
    private Serializable convert(final Serializable value, final Class<?> toClass) {
        if (value instanceof final BigDecimal bigDecimalValue) {
            if (Long.class.equals(toClass)) {
                return bigDecimalValue.longValueExact();
            }
            if (Integer.class.equals(toClass)) {
                return bigDecimalValue.intValueExact();
            }
        }
        if (value.getClass() != toClass) {
            _log.warn("No converter available for: {} -> {}", value.getClass().getName(), toClass.getName());
        }
        return value;
    }

    /**
     * {@inheritDoc}
     *
     * Remove all objects from the the Hibernate second level cache regions.
     *
     * @see ecmwf.common.database.Broker#clearCache()
     */
    @Override
    public void clearCache() {
        cache.evictAllRegions(); // Clear all caches (first and second level)
        _log.debug("Cache cleared for all entities");
    }

    /**
     * Validates that the provided SQL string can be safely represented using the ISO-8859-1 (Latin-1) character
     * encoding. This check helps detect characters that may cause JDBC or database-level collation errors (e.g.,
     * "Illegal mix of collations") when the database or connection expects Latin-1 encoded input.
     */
    private static void validateSqlEncoding(final String sql) throws BrokerException {
        final var latinBytes = sql.getBytes(StandardCharsets.ISO_8859_1);
        final var roundTrip = new String(latinBytes, StandardCharsets.ISO_8859_1);
        if (!roundTrip.equals(sql)) {
            throw new BrokerException("Only Latin-1 characters allowed");
        }
    }

    /**
     * {@inheritDoc}
     *
     * This method takes an SQL query as input and returns a ResultSet.
     *
     * Before executing the query, it sets the connection to read-only mode and sets the session's default read-only
     * mode to true. Then, it executes the query using the doReturningWork method of the session, which allows the query
     * to be executed on the underlying JDBC connection.
     *
     * If the query execution results in an exception, the method catches the exception, logs it, and throws a
     * BrokerException.
     *
     * @see ecmwf.common.database.Broker#executeQuery(java.lang.String)
     */
    @Override
    public CloseableResultSetWrapper executeQuery(final boolean release, final String sql, final int timeout)
            throws BrokerException, SQLException {
        return executeQuery(release, sql, timeout, new Object[0]);
    }

    @Override
    public CloseableResultSetWrapper executeQuery(final boolean release, final String sql, final int timeout,
            final Object[] parameters) throws BrokerException, SQLException {
        validateSqlEncoding(sql);
        setReadOnly(true);
        session.setDefaultReadOnly(true);
        if (release)
            closed.set(true); // The release() method will be used instead
        try {
            return session.doReturningWork(connection -> {
                final var trimmedSql = sql.trim();
                final var lower = trimmedSql.toLowerCase(Locale.ROOT);
                if (lower.startsWith("set session") && lower.contains("for select")) {
                    if (parameters.length != 0) {
                        throw new SQLException("Bound selects require a single statement; use #timeout instead");
                    }
                    final var forIndex = lower.indexOf("for select");
                    final var setStmt = trimmedSql.substring(0, forIndex).trim();
                    final var selectStmt = trimmedSql.substring(forIndex + "for ".length()).trim();

                    try (var setStatement = connection.createStatement()) {
                        if (timeout >= 0)
                            setStatement.setQueryTimeout(timeout);
                        setStatement.execute(setStmt);
                    }
                    return createStreamingResultSet(connection, selectStmt, timeout, parameters);
                } else {
                    return createStreamingResultSet(connection, sql, timeout, parameters);
                }
            });
        } catch (final Exception e) {
            if (parameters.length == 0) {
                _log.error("executeQuery: {}", sql, e);
            } else {
                _log.error("Bound executeQuery failed");
            }
            throw new BrokerException(e);
        }
    }

    /**
     * Create a ResultSet with proper fetch size and resource handling.
     *
     * @param connection
     *            the connection
     * @param sql
     *            the sql
     *
     * @return the closeable result set wrapper
     *
     * @throws SQLException
     *             the SQL exception
     */
    private CloseableResultSetWrapper createStreamingResultSet(final Connection connection, final String sql,
            final int timeout, final Object[] parameters) throws SQLException {
        if (ENABLE_STREAMING_FETCH || parameters.length != 0) {
            PreparedStatement ps = null;
            try {
                ps = connection.prepareStatement(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
                // MySQL's streaming sentinel is not accepted by MariaDB or other JDBC drivers.
                ps.setFetchSize(ENABLE_STREAMING_FETCH
                        && connection.getMetaData().getDriverName().toLowerCase(Locale.ROOT).contains("mysql")
                                ? Integer.MIN_VALUE : FETCH_SIZE);
                if (timeout >= 0)
                    ps.setQueryTimeout(timeout);
                for (var i = 0; i < parameters.length; i++) {
                    bindJdbc(ps, i + 1, parameters[i]);
                }
                return new CloseableResultSetWrapper(ps, ps.executeQuery());
            } catch (final Exception ex) {
                if (ps != null) {
                    try {
                        ps.close();
                    } catch (final Exception closeEx) {
                        _log.warn("Failed to close PreparedStatement after failure", closeEx);
                    }
                }
                throw ex;
            }
        } else {
            Statement statement = null;
            try {
                statement = connection.createStatement();
                statement.setFetchSize(FETCH_SIZE);
                if (timeout >= 0)
                    statement.setQueryTimeout(timeout);
                return new CloseableResultSetWrapper(statement, statement.executeQuery(sql));
            } catch (final Exception ex) {
                if (statement != null) {
                    try {
                        statement.close();
                    } catch (final Exception closeEx) {
                        _log.warn("Failed to close Statement after failure", closeEx);
                    }
                }
                throw ex;
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * This method takes a SQL query as input and executes it against the database. It sets the session to be not
     * read-only, then creates a StringBuilder instance to keep track of the number of rows affected by the query. It
     * then executes the query by creating a Statement instance from the database connection and calling its
     * executeUpdate method, which returns an integer representing the number of rows affected. Finally, it clears the
     * session and returns the number of rows as an integer. If any errors occur during the execution of the query, it
     * logs an error message and throws a SQLException. *
     *
     * @see ecmwf.common.database.Broker#executeUpdate(java.lang.String)
     */
    @Override
    public int executeUpdate(final String sql, final int timeout) throws BrokerException, SQLException {
        return executeUpdate(sql, timeout, new Object[0]);
    }

    @Override
    public int executeUpdate(final String sql, final int timeout, final Object[] parameters)
            throws BrokerException, SQLException {
        validateSqlEncoding(sql);
        setReadOnly(false);
        final var affectedRows = new int[1]; // or use AtomicInteger
        final var tx = session.getTransaction();
        final var startTransaction = !tx.isActive();
        try {
            if (startTransaction) {
                session.beginTransaction();
            }
            session.doWork(connection -> {
                if (parameters.length != 0) {
                    try (var statement = prepareStatement(connection, sql, parameters, timeout < 0 ? 0 : timeout)) {
                        affectedRows[0] = statement.executeUpdate();
                    }
                } else {
                    try (var statement = connection.createStatement()) {
                        if (timeout >= 0)
                            statement.setQueryTimeout(timeout);
                        affectedRows[0] = statement.executeUpdate(sql);
                    }
                }
            });
            if (startTransaction) {
                tx.commit();
            }
        } catch (final Exception e) {
            if (startTransaction && tx.isActive()) {
                tx.rollback();
            }
            if (parameters.length == 0) {
                _log.error("executeUpdate: {}", sql, e);
            } else {
                _log.error("Bound executeUpdate failed");
            }
            if (e instanceof final SQLException se) {
                throw se;
            }
            throw new BrokerException(e);
        } finally {
            session.clear();
        }
        return affectedRows[0];
    }

    /**
     * {@inheritDoc}
     *
     * This is a method that retrieves a specific object from the database using its primary key. It takes an object as
     * a parameter and returns an object of the same type.
     *
     * It first sets the session to read-only mode to prevent any modifications to the object. Then, it retrieves the
     * primary key value of the input object using the getObjectIdentifier method. Finally, it uses the session.find
     * method to retrieve the object with the specified primary key from the database. If the object is not found, it
     * returns null.
     *
     * @see ecmwf.common.database.Broker#get(ecmwf.common.database.DataBaseObject)
     */
    @SuppressWarnings("unchecked")
    @Override
    public <T extends DataBaseObject> T get(final T object) {
        setReadOnly(true);
        session.setDefaultReadOnly(true);
        try {
            return trackNotificationBaseline((T) session.find(object.getClass(), getObjectIdentifier(object, session)));
        } catch (final HibernateException e) {
            _log.error("get", e);
            throw e;
        }
    }

    /**
     * {@inheritDoc}
     *
     * This method returns an iterator for all instances of a given class (specified by the target parameter) that are
     * currently persisted in the database. It sets the session to read-only mode and creates a CriteriaQuery object to
     * build the query. Then, it creates a Query object from the CriteriaQuery and executes the query to get the list of
     * results. Finally, it returns an iterator for the list of results. If there is any error, it logs the error and
     * throws a HibernateException.
     *
     * @see ecmwf.common.database.Broker#getIterator(java.lang.Class)
     */
    @Override
    public <T extends DataBaseObject> CloseableIterator<T> getIterator(final Class<T> target) throws BrokerException {
        setReadOnly(true);
        session.setDefaultReadOnly(true);
        ScrollableResults<T> results = null;
        try {
            final var cb = session.getCriteriaBuilder();
            final CriteriaQuery<T> cq = cb.createQuery(target);
            cq.from(target);
            final Query<T> query = session.createQuery(cq);
            query.setFetchSize(FETCH_SIZE);
            query.setReadOnly(true);
            query.setCacheable(false);
            results = query.scroll(ScrollMode.FORWARD_ONLY);
            closed.set(true); // The release() method will be used instead
            final var finalResults = results; // effectively final for lambda/closure
            return new CloseableIterator<>() {
                private boolean hasNextChecked = false;
                private boolean hasNext = false;

                @Override
                public boolean hasNext() {
                    if (!hasNextChecked) {
                        hasNext = finalResults.next();
                        hasNextChecked = true;
                    }
                    return hasNext;
                }

                @Override
                public T next() {
                    if (!hasNext()) {
                        throw new NoSuchElementException("No more results");
                    }
                    hasNextChecked = false;
                    return trackNotificationBaseline(finalResults.get());
                }

                @Override
                public void close() {
                    finalResults.close();
                }
            };
        } catch (final HibernateException e) {
            if (results != null) {
                try {
                    results.close();
                } catch (final Exception closeEx) {
                    _log.warn("Failed to close ScrollableResults after exception", closeEx);
                }
            }
            _log.error("getIterator: {}", target.getName(), e);
            throw new BrokerException("Unable to retrieve data");
        }
    }

    /**
     * {@inheritDoc}
     *
     * This method returns an iterator over a list of database objects of a specific type, based on a given SQL query.
     * The SQL query is passed as a string parameter, and the type of the objects to be retrieved is passed as a generic
     * type parameter.
     *
     * Inside the method, it sets the session to be read-only and creates a native SQL query using the
     * createNativeQuery() method of the session object, passing the SQL string and the target class. It sets the fetch
     * size and cacheable properties of the query, and returns an iterator over the list of results obtained by
     * executing the query using the list() method of the query object.
     *
     * If any HibernateException occurs, it logs an error message and throws the exception.
     *
     * @see ecmwf.common.database.Broker#getIterator(java.lang.Class, java.lang.String)
     */
    @Override
    public <T extends DataBaseObject> CloseableIterator<T> getIterator(final Class<T> target, final String sql,
            final int timeout) throws BrokerException {
        return getIterator(target, sql, timeout, new Object[0]);
    }

    @Override
    public <T extends DataBaseObject> CloseableIterator<T> getIterator(final Class<T> target, final String sql,
            final int timeout, final Object[] parameters) throws BrokerException {
        validateSqlEncoding(sql);
        setReadOnly(true);
        session.setDefaultReadOnly(true);
        ScrollableResults<T> results = null;
        try {
            final NativeQuery<T> query = session.createNativeQuery(sql, target);
            for (var i = 0; i < parameters.length; i++) {
                if (parameters[i] instanceof SQLBindings.TypedNull typed) {
                    query.setParameter(i + 1, null, typed.javaType());
                } else {
                    query.setParameter(i + 1, parameters[i]);
                }
            }
            if (timeout >= 0)
                query.setTimeout(timeout);
            query.setFetchSize(FETCH_SIZE);
            query.setReadOnly(true);
            query.setCacheable(false);
            results = query.scroll(ScrollMode.FORWARD_ONLY);
            closed.set(true); // The release() method will be used instead
            final var finalResults = results; // effectively final
            return new CloseableIterator<>() {
                private boolean hasNextChecked = false;
                private boolean hasNext = false;

                @Override
                public boolean hasNext() {
                    if (!hasNextChecked) {
                        hasNext = finalResults.next();
                        hasNextChecked = true;
                    }
                    return hasNext;
                }

                @Override
                public T next() {
                    if (!hasNext()) {
                        throw new NoSuchElementException("No more results");
                    }
                    hasNextChecked = false;
                    return trackNotificationBaseline(finalResults.get());
                }

                @Override
                public void close() {
                    finalResults.close();
                }
            };
        } catch (final HibernateException e) {
            if (results != null) {
                try {
                    results.close();
                } catch (final Exception closeEx) {
                    _log.warn("Failed to close ScrollableResults after exception", closeEx);
                }
            }

            if (parameters.length == 0) {
                _log.error("getIterator: {} -> {}", target.getName(), sql, e);
            } else {
                _log.error("Bound getIterator failed: {}", target.getName());
            }
            throw new BrokerException("Unable to retrieve data");
        }
    }

    private static <T extends DataBaseObject> T trackNotificationBaseline(final T object) {
        if (object instanceof final DataTransfer transfer && transfer.notificationRevision > 0) {
            transfer.rememberNotificationBaseline();
        }
        return object;
    }

    /**
     * {@inheritDoc}
     *
     * This method is retrieving the primary key values of a given DataBaseObject instance. It first gets the Class
     * object of the object and then retrieves the ListIterator of the columns that make up the primary key of the
     * database table associated with the object. It then iterates over the primary key columns and gets the
     * corresponding field from the object using reflection. The value of each field is added to a List of keys, which
     * is then converted to an array of String and returned.
     *
     * @see ecmwf.common.database.Broker#getPrimaryKeyValues(ecmwf.common.database. DataBaseObject)
     */
    @Override
    public Object[] getPrimaryKeyValues(final DataBaseObject object)
            throws IllegalArgumentException, IllegalAccessException, NoSuchFieldException, SecurityException {
        final Class<? extends DataBaseObject> clazz = object.getClass();
        final var primaryKeyIterator = HibernateSessionFactory.getMetadata().getEntityBinding(clazz.getName())
                .getTable().getPrimaryKey().getColumns().listIterator();
        final List<Object> keys = new ArrayList<>();
        while (primaryKeyIterator.hasNext()) {
            keys.add(clazz.getDeclaredField(primaryKeyIterator.next().getName()).get(object));
        }
        return keys.toArray(new Object[keys.size()]);
    }

    /**
     * {@inheritDoc}
     *
     * This method performs a delete of the given object.
     *
     * @see ecmwf.common.database.Broker#delete(ecmwf.common.database.DataBaseObject)
     */
    @Override
    public void delete(final DataBaseObject object) {
        retryablePerform(ExecuteOperation.DELETE, object, RETRY_TRANSACTION_COUNT);
    }

    /**
     * {@inheritDoc}
     *
     * This method performs a save or update of the given object depending on the update parameter.
     *
     * @see ecmwf.common.database.Broker#store(ecmwf.common.database.DataBaseObject, boolean)
     */
    @Override
    public void store(final DataBaseObject object, final boolean update) {
        retryablePerform(update ? ExecuteOperation.UPDATE : ExecuteOperation.SAVE, object,
                object instanceof Destination ? 0 : RETRY_TRANSACTION_COUNT);
    }

    /**
     * This method performs a CRUD (Create, Read, Update, Delete) operation on the underlying database object. It begins
     * by setting the connection to read-write mode. It then begins a transaction and executes the specified operation
     * (saveOrUpdate, save, update, or delete) on the specified database object. If an exception occurs during the
     * transaction, the transaction is rolled back and the exception is rethrown. Finally, the Hibernate session is
     * cleared.
     *
     * @param operation
     *            the operation
     * @param object
     *            the object
     */
    private void perform(final ExecuteOperation operation, final DataBaseObject object) {
        setReadOnly(false);
        final var verifyRevision = operation == ExecuteOperation.UPDATE && object instanceof DataTransfer
                && TransferNotificationRevisionType.isMapped(session);
        performTransaction(operation, object, verifyRevision, 0);
    }

    private DataBaseObject accountCredentials(final DataBaseObject object, final boolean update) {
        if (object instanceof final WebUser user) {
            final var hashWrites = Cnf.at("LocalPasswords", "hashWritesEnabled", true);
            final var copy = (WebUser) user.clone();
            final var current = update ? session.find(WebUser.class, user.getId(), LockMode.PESSIMISTIC_WRITE) : null;
            copy.WEU_PASSWORD = current != null ? current.WEU_PASSWORD : null;
            copy.WEU_PASSWORD_HASH = current != null ? current.WEU_PASSWORD_HASH : null;
            if (LocalPassword.isSet(user.getPassword())) {
                if (hashWrites || copy.WEU_PASSWORD_HASH != null) {
                    copy.WEU_PASSWORD_HASH = LocalPassword.hash(user.getPassword());
                    copy.WEU_PASSWORD = null;
                } else {
                    copy.WEU_PASSWORD = user.getPassword();
                }
            }
            copy.setPassword(null);
            return copy;
        }
        if (object instanceof final IncomingUser user) {
            final var hashWrites = Cnf.at("LocalPasswords", "hashWritesEnabled", true);
            final var copy = (IncomingUser) user.clone();
            final var current = update ? session.find(IncomingUser.class, user.getId(), LockMode.PESSIMISTIC_WRITE)
                    : null;
            copy.INU_PASSWORD = current != null ? current.INU_PASSWORD : null;
            copy.INU_PASSWORD_HASH = current != null ? current.INU_PASSWORD_HASH : null;
            copy.INU_S3_SECRET = current != null ? current.INU_S3_SECRET : null;
            if (LocalPassword.isSet(user.getPassword())) {
                if (hashWrites || copy.INU_PASSWORD_HASH != null || copy.INU_S3_SECRET != null) {
                    copy.INU_PASSWORD_HASH = LocalPassword.hash(user.getPassword());
                } else {
                    copy.INU_PASSWORD = user.getPassword();
                }
            }
            if (user.disableS3Secret() || user.newS3Secret() != null) {
                if (!hashWrites || user.disableS3Secret() && user.newS3Secret() != null) {
                    throw new IllegalArgumentException("Cannot apply the requested S3 credential change");
                }
                if (copy.INU_PASSWORD_HASH == null && LocalPassword.isSet(copy.INU_PASSWORD)) {
                    copy.INU_PASSWORD_HASH = LocalPassword.hash(copy.INU_PASSWORD);
                }
                try {
                    copy.INU_S3_SECRET = user.disableS3Secret() ? ""
                            : S3SigningSecret.store(user.getId(), user.newS3Secret());
                } catch (final Exception _) {
                    throw new IllegalArgumentException(
                            "Cannot store S3 secret: enter a valid secret and check the encryption configuration");
                }
                copy.INU_PASSWORD = null;
            }
            copy.setPassword(null);
            copy.setNewS3Secret(null);
            copy.setDisableS3Secret(false);
            return copy;
        }
        return object;
    }

    private void performTransaction(final ExecuteOperation operation, final DataBaseObject object,
            final boolean verifyRevision, final int revisionRetries) {
        rollbackCandidates.add(object);
        DataTransfer versionSource = null;
        DataTransfer versionSnapshot = null;
        try {
            session.beginTransaction();
            DataTransfer versioned = null;
            switch (operation) {
            case SAVE:
                session.persist(accountCredentials(object, false));
                break;
            case UPDATE:
                var updateObject = accountCredentials(object, true);
                if (verifyRevision && object instanceof final DataTransfer transfer
                        && transfer.notificationRevision > 0) {
                    versionSource = transfer;
                    synchronized (transfer) {
                        versionSnapshot = (DataTransfer) transfer.clone();
                    }

                    updateObject = versionSnapshot;
                }
                final var merged = session.merge(updateObject);
                if (verifyRevision) {
                    session.lock(merged, LockMode.OPTIMISTIC);
                    versioned = (DataTransfer) merged;
                }
                break;
            case DELETE:
                session.remove(object);
                break;
            }
            session.flush();
            if (versioned != null) {
                // A no-op merge otherwise performs no database version check.
                verifyTransferRevision(versioned);
            }
            session.getTransaction().commit();
            if (versioned != null && versionSource != null) {
                synchronized (versionSource) {
                    if (samePersistentState(versionSource, versionSnapshot)) {
                        versionSource.notificationRevision = versioned.notificationRevision;
                        versionSource.rememberNotificationBaseline();
                    }
                }
            }
        } catch (final RuntimeException e) {
            _log.warn("perform", e);
            try {
                if (session.getTransaction().isActive()) {
                    session.getTransaction().rollback();
                }
            } catch (final RuntimeException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            restoreAfterRollback(e);
            for (var cause = (Throwable) e; cause != null; cause = cause.getCause()) {
                if (cause instanceof final StaleObjectStateException stale) {
                    try {
                        cache.evictEntityData(stale.getEntityName(), stale.getIdentifier());
                    } catch (final RuntimeException evictionFailure) {
                        e.addSuppressed(evictionFailure);
                    }
                    break;
                } else if (cause instanceof final OptimisticEntityLockException optimistic
                        && optimistic.getEntity() instanceof final DataTransfer transfer) {
                    try {
                        cache.evictEntityData(DataTransfer.class, transfer.getId());
                    } catch (final RuntimeException evictionFailure) {
                        e.addSuppressed(evictionFailure);
                    }
                    break;
                }
            }
            if (versionSource != null && optimisticConflict(e)) {
                try {
                    final var refresh = refreshRevision(versionSource);
                    if (refresh == RevisionRefresh.UNCHANGED) {
                        _log.debug("Refreshed unchanged DataTransfer-{} after a revision conflict",
                                versionSource.getId());
                        return;
                    }
                    if (refresh == RevisionRefresh.MERGED && revisionRetries < RETRY_TRANSACTION_COUNT) {
                        session.clear();
                        performTransaction(operation, object, verifyRevision, revisionRetries + 1);
                        return;
                    }
                } catch (final RuntimeException refreshFailure) {
                    e.addSuppressed(refreshFailure);
                }
            }
            throw e;
        } finally {
            rollbackCandidates.clear();
            session.clear();
        }
    }

    private static boolean optimisticConflict(final Throwable failure) {
        for (var cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof StaleObjectStateException || cause instanceof OptimisticEntityLockException
                    || cause instanceof jakarta.persistence.OptimisticLockException) {
                return true;
            }
        }
        return false;
    }

    private RevisionRefresh refreshRevision(final DataTransfer transfer) {
        final long failedRevision;
        synchronized (transfer) {
            failedRevision = transfer.notificationRevision;
            if (failedRevision <= 0) {
                return RevisionRefresh.CONFLICT;
            }
        }
        final var factory = HibernateSessionFactory.getSessionFactory();
        if (factory == null) {
            return RevisionRefresh.CONFLICT;
        }
        try (final var currentSession = factory.openSession()) {
            currentSession.setCacheMode(org.hibernate.CacheMode.IGNORE);
            final var transaction = currentSession.beginTransaction();
            try {
                currentSession.doWork(connection -> causalWork(connection, current -> {
                    try (final var query = prepareStatement(current, "SELECT DAT_ID FROM DATA_TRANSFER WHERE DAT_ID=?",
                            transfer.getId()); final var rows = query.executeQuery()) {
                        if (!rows.next()) {
                            throw new SQLException("Notification transfer no longer exists");
                        }
                    }
                    return null;
                }));
                final var stored = currentSession.find(DataTransfer.class, transfer.getId());
                if (stored == null) {
                    transaction.rollback();
                    return RevisionRefresh.CONFLICT;
                }
                synchronized (transfer) {
                    if (transfer.notificationRevision != failedRevision) {
                        transaction.rollback();
                        return RevisionRefresh.CONFLICT;
                    }
                    final var refresh = reconcileTransferState(transfer, stored);
                    if (refresh == RevisionRefresh.CONFLICT) {
                        transaction.rollback();
                        return refresh;
                    }
                    transfer.notificationRevision = stored.notificationRevision;
                    transfer.rememberNotificationBaseline(stored);
                    transaction.commit();
                    return refresh;
                }
            } catch (final RuntimeException failure) {
                if (transaction.isActive()) {
                    transaction.rollback();
                }
                throw failure;
            }
        }
    }

    private RevisionRefresh reconcileTransferState(final DataTransfer transfer, final DataTransfer stored) {
        if (samePersistentState(transfer, stored)) {
            return RevisionRefresh.UNCHANGED;
        }
        final var baseline = transfer.notificationBaseline();
        if (baseline == null || baseline.getId() != transfer.getId()
                || baseline.notificationRevision != transfer.notificationRevision) {
            return RevisionRefresh.CONFLICT;
        }
        final var factory = session.getSessionFactory().unwrap(SessionFactoryImplementor.class);
        final var mapping = factory.getMappingMetamodel().getEntityDescriptor(DataTransfer.class);
        final var local = mapping.getValues(transfer);
        final var base = mapping.getValues(baseline);
        final var remote = mapping.getValues(stored);
        final var merged = local.clone();
        final var updateable = mapping.getPropertyUpdateability();
        final var types = mapping.getPropertyTypes();
        for (var i = 0; i < updateable.length; i++) {
            if (!updateable[i] || mapping.isVersioned() && i == mapping.getVersionPropertyIndex()) {
                continue;
            }
            final var localChanged = !types[i].isEqual(local[i], base[i], factory);
            final var remoteChanged = !types[i].isEqual(remote[i], base[i], factory);
            if (localChanged && remoteChanged && !types[i].isEqual(local[i], remote[i], factory)) {
                return RevisionRefresh.CONFLICT;
            }
            if (!localChanged || remoteChanged) {
                merged[i] = remote[i];
            }
        }
        mapping.setValues(transfer, merged);
        return RevisionRefresh.MERGED;
    }

    private boolean samePersistentState(final DataBaseObject left, final DataBaseObject right) {
        final var factory = session.getSessionFactory().unwrap(SessionFactoryImplementor.class);
        final var mapping = factory.getMappingMetamodel().getEntityDescriptor(left.getClass());
        final var before = mapping.getValues(left);
        final var snapshot = mapping.getValues(right);
        final var updateable = mapping.getPropertyUpdateability();
        final var types = mapping.getPropertyTypes();
        for (var i = 0; i < updateable.length; i++) {
            if (updateable[i] && (!mapping.isVersioned() || i != mapping.getVersionPropertyIndex())
                    && !types[i].isEqual(before[i], snapshot[i], factory)) {
                return false;
            }
        }
        return true;
    }

    private void verifyTransferRevision(final DataTransfer transfer) {
        session.doWork(connection -> causalWork(connection, current -> {
            try (final var query = prepareStatement(current, """
                    SELECT DAT_NOTIFICATION_REVISION FROM DATA_TRANSFER WHERE DAT_ID=? FOR UPDATE
                    """, transfer.getId()); final var rows = query.executeQuery()) {
                if (!rows.next() || rows.getLong(1) != transfer.notificationRevision || rows.wasNull()) {
                    throw new OptimisticEntityLockException(transfer, "Notification transfer revision changed");
                }
            }
            return null;
        }));
    }

    /**
     * Perform the request and retry if required.
     *
     * @param operation
     *            the operation
     * @param object
     *            the object
     * @param retryCount
     *            the retry count
     */
    private void retryablePerform(final ExecuteOperation operation, final DataBaseObject object, final int retryCount) {
        try {
            perform(operation, object);
        } catch (final TransactionException e) {
            if ((retryCount <= 0) || !worthRetrying(e)) {
                throw e;
            }
            try {
                Thread.sleep(RETRY_TRANSACTION_DELAY);
            } catch (final InterruptedException _) {
                Thread.currentThread().interrupt();
            }
            retryablePerform(operation, object, retryCount - 1);
        }
    }

    /**
     * Worth retrying?.
     *
     * @param e
     *            the e
     *
     * @return true, if successful
     */
    private static boolean worthRetrying(final TransactionException e) {
        if (e.getCause() instanceof final SQLTransactionRollbackException rollbackException) {
            final var message = rollbackException.getMessage();
            return message != null && message.indexOf("try restarting transaction") != -1;
        }
        return false;
    }

    /**
     * {@inheritDoc}
     *
     * This method is checking if the underlying hibernate session is closed.
     *
     * @see ecmwf.common.database.Broker#isClosed()
     */
    @Override
    public boolean isClosed() {
        return !session.isOpen();
    }

    /**
     * {@inheritDoc}
     *
     * This method is closing the underlying hibernate session.
     *
     * @see ecmwf.common.database.Broker#close()
     */
    @Override
    public void close() {
        if (closed.compareAndSet(false, true) && session.isOpen())
            closeSession();
    }

    /**
     * {@inheritDoc}
     *
     * This method is releasing the underlying hibernate session.
     *
     * @see ecmwf.common.database.Broker#release()
     */
    @Override
    public void release() {
        if (released.compareAndSet(false, true) && session.isOpen())
            closeSession();
    }

    /**
     * Close session.
     */
    private void closeSession() {
        var closedSuccessfully = true;
        try {
            session.close();
        } catch (final Exception e) {
            closedSuccessfully = false;
            _log.warn("Failed to close session", e);
        } finally {
            TRACKER.onClose(closedSuccessfully);
        }
    }

    /**
     * This class is tracking the activity of a database node.
     *
     * The class has several fields, including a DecimalFormat object called "format" (used to format numbers with two
     * decimal points), a "startup" long that stores the system time when the object was created, and two AtomicLong
     * objects called "reads" and "writes" that are used to track the number of read and write operations performed on
     * the node.
     *
     * The constructor for the NodeActivity class takes a "hostAddress" argument, which is used to identify the database
     * node being tracked.
     *
     * The class also has a method called "getAvgPerSec" that takes an AtomicLong object called "count" and returns a
     * string representation of the average number of operations per second for that count, based on the time elapsed
     * since the object was created.
     *
     * The main method in the class is "update", which takes a boolean argument called "read" that indicates whether a
     * read or write operation has been performed. The method updates the appropriate AtomicLong object and, if the
     * number of operations is a multiple of a constant called "DEBUG_FREQUENCY", it logs a message to a logger called
     * "_log" indicating the number of reads and writes, along with their respective average operations per second. The
     * message includes the hostAddress of the node being tracked.
     */
    private static final class NodeActivity {

        /** The Constant format. */
        static final DecimalFormat format = new DecimalFormat("0.00");

        /** The startup. */
        final long startup = System.currentTimeMillis();

        /** The reads. */
        final AtomicLong reads = new AtomicLong(0);

        /** The writes. */
        final AtomicLong writes = new AtomicLong(0);

        /** The host address. */
        final String hostAddress;

        /**
         * Instantiates a new node activity.
         *
         * @param hostAddress
         *            the host address
         */
        NodeActivity(final String hostAddress) {
            this.hostAddress = hostAddress;
        }

        /**
         * Gets the avg per sec.
         *
         * @param count
         *            the count
         *
         * @return the avg per sec
         */
        String getAvgPerSec(final AtomicLong count) {
            return format.format(count.get() / ((System.currentTimeMillis() - startup) / 1000d));
        }

        /**
         * Update.
         *
         * @param read
         *            the read
         */
        void update(final boolean read) {
            if ((read ? reads : writes).updateAndGet(c -> c == Long.MAX_VALUE ? 1 : c + 1) % DEBUG_FREQUENCY == 0
                    && _log.isDebugEnabled()) {
                _log.debug("Database node {}: Reads: {} ({}/sec avg) Writes: {} ({}/sec avg)", hostAddress, reads,
                        getAvgPerSec(reads), writes, getAvgPerSec(writes));
            }
        }
    }
}
