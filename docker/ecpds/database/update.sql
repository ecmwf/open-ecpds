-- ECPDS database update for an existing installation.
--
-- Brings a database created from an earlier ecpds.sql up to date with the ecpds.sql of this release.
-- It only contains what changed since the previous release, never touches data, and can be run
-- again: a change that is already applied is skipped.
--
-- Changes in this update:
--   * API_EVENT: index apiEventDate on APE_DATE. The event log and ranking tools of the operational
--     API (MCP and REST) read the API events of a time window; without the index a window without a
--     client reads the whole table.
--   * PRODUCT_STATUS: index productStatusSchedule on PRS_SCHEDULE_TIME. The product tools of the
--     operational API read the steps of the products scheduled in a time window; without the index
--     they read the whole table.
--   * TRANSFER_HISTORY: column TRS_NAME, the transfer server that ran the attempt. Each history entry
--     now records it, so the operational API (MCP and REST) can say which server a failure happened on
--     instead of the one the transfer was last given to. The older entries keep an empty value. The
--     column is added instantly (ALGORITHM=INSTANT): the table is not rebuilt.
--   * TRANSFER_TRACE: new table. The transfer module (SFTP, FTP, FTPS, S3, HTTP, WebDAV, GCS, Azure, FDB, Exec and ECauth) reports what happened during a
--     delivery attempt (protocol versions, negotiated algorithms, authentication methods, the steps
--     with their timing, how it ended, the socket statistics). It is stored for the failed attempts
--     (host option ectrans.trace: off, failures, all) and purged after 14 days. It is read by the
--     operational API (MCP and REST) to diagnose a host. No foreign key: nothing else changes.
--   * AI_API_TRAFFIC and AI_API_TRAFFIC_DAILY: new tables. They keep, for each web user, the calls made
--     with the personal access tokens (AI clients and the REST API): the number of calls, the failed
--     ones, the ones refused by a limit and the time spent, per hour (kept 7 days) and per day. The
--     Monitor shows them on the AI & API Traffic pages. No foreign key: nothing else changes.
--
--   * UPLOAD_HISTORY is retired: the table is no longer written or read (the deliveries are read
--     from DATA_TRANSFER, which already holds the host and the times). It can be dropped once the
--     Master and the Monitors run this release: see the DROP TABLE at the end of this file (commented
--     out; it frees the space of the table, several GB on a busy system).
--
-- The indexes are built in place (ALGORITHM=INPLACE, LOCK=NONE): reads and writes continue while an
-- index is built, and the statement fails instead of blocking if that is not possible. The time and
-- the disk space needed grow with the size of the tables. Take a backup first as for any change.
--
-- Execute:  mariadb ecpds < update.sql
-- Check:    SHOW INDEX FROM API_EVENT;  SHOW INDEX FROM PRODUCT_STATUS;
-- Roll back: ALTER TABLE API_EVENT DROP INDEX apiEventDate;
--            ALTER TABLE PRODUCT_STATUS DROP INDEX productStatusSchedule;
--            ALTER TABLE TRANSFER_HISTORY DROP COLUMN TRS_NAME;
--            DROP TABLE IF EXISTS TRANSFER_TRACE;
--            DROP TABLE IF EXISTS AI_API_TRAFFIC;
--            DROP TABLE IF EXISTS AI_API_TRAFFIC_DAILY;

DELIMITER //
BEGIN NOT ATOMIC
  IF DATABASE() IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Select the ecpds database: mariadb ecpds < update.sql';
  END IF;
  IF (SELECT COUNT(*) FROM information_schema.TABLES
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('API_EVENT', 'PRODUCT_STATUS', 'TRANSFER_HISTORY')) <> 3 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tables API_EVENT, PRODUCT_STATUS and TRANSFER_HISTORY not found: this is not an ECPDS database';
  END IF;
  ALTER TABLE API_EVENT ADD INDEX IF NOT EXISTS apiEventDate (APE_DATE), ALGORITHM=INPLACE, LOCK=NONE;
  ALTER TABLE PRODUCT_STATUS ADD INDEX IF NOT EXISTS productStatusSchedule (PRS_SCHEDULE_TIME), ALGORITHM=INPLACE, LOCK=NONE;
  ALTER TABLE TRANSFER_HISTORY ADD COLUMN IF NOT EXISTS TRS_NAME varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL, ALGORITHM=INSTANT;
  CREATE TABLE IF NOT EXISTS TRANSFER_TRACE (
    `TRT_ID` bigint(20) NOT NULL DEFAULT 0,
    `DAT_ID` decimal(10,0) NOT NULL DEFAULT 0,
    `HOS_NAME` decimal(10,0) DEFAULT NULL,
    `DES_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
    `TRS_NAME` varchar(32) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
    `TRT_TIME` decimal(20,0) NOT NULL DEFAULT 0,
    `TRT_PROTOCOL` varchar(16) CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
    `TRT_ERROR` smallint(6) NOT NULL DEFAULT 0,
    `TRT_TEXT` text CHARACTER SET latin1 COLLATE latin1_bin DEFAULT NULL,
    PRIMARY KEY (`TRT_ID`),
    KEY `TRANSFER_TRACE_DES_NAME_TRT_TIME` (`DES_NAME`,`TRT_TIME`),
    KEY `TRANSFER_TRACE_DAT_ID` (`DAT_ID`),
    KEY `TRANSFER_TRACE_TRT_TIME` (`TRT_TIME`)
  ) ENGINE=InnoDB DEFAULT CHARSET=latin1 COLLATE=latin1_swedish_ci;
  CREATE TABLE IF NOT EXISTS AI_API_TRAFFIC (
    `AAT_USER` varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
    `AAT_TIME` datetime NOT NULL,
    `AAT_CALLS` bigint NOT NULL DEFAULT 0,
    `AAT_ERRORS` bigint NOT NULL DEFAULT 0,
    `AAT_LIMITED` bigint NOT NULL DEFAULT 0,
    `AAT_DURATION` bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (`AAT_USER`, `AAT_TIME`),
    KEY `aiApiTrafficTime` (`AAT_TIME`)
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;
  CREATE TABLE IF NOT EXISTS AI_API_TRAFFIC_DAILY (
    `AAD_USER` varchar(64) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT '',
    `AAD_DATE` date NOT NULL,
    `AAD_CALLS` bigint NOT NULL DEFAULT 0,
    `AAD_ERRORS` bigint NOT NULL DEFAULT 0,
    `AAD_LIMITED` bigint NOT NULL DEFAULT 0,
    `AAD_DURATION` bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (`AAD_USER`, `AAD_DATE`),
    KEY `aiApiTrafficDailyDate` (`AAD_DATE`)
  ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_unicode_ci;
END//
DELIMITER ;

SHOW INDEX FROM API_EVENT WHERE Key_name = 'apiEventDate';
SHOW INDEX FROM PRODUCT_STATUS WHERE Key_name = 'productStatusSchedule';
SHOW COLUMNS FROM TRANSFER_HISTORY LIKE 'TRS_NAME';
SHOW CREATE TABLE TRANSFER_TRACE;
SHOW CREATE TABLE AI_API_TRAFFIC;
SHOW CREATE TABLE AI_API_TRAFFIC_DAILY;

-- Retired table UPLOAD_HISTORY: run this ONLY after every Master and Monitor runs this release
-- (an older Master still writes to it). Take a backup first; the table is not used anymore.
-- DROP TABLE IF EXISTS UPLOAD_HISTORY;
