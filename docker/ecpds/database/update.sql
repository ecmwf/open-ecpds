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

DELIMITER //
BEGIN NOT ATOMIC
  IF DATABASE() IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Select the ecpds database: mariadb ecpds < update.sql';
  END IF;
  IF (SELECT COUNT(*) FROM information_schema.TABLES
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('API_EVENT', 'PRODUCT_STATUS')) <> 2 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tables API_EVENT and PRODUCT_STATUS not found: this is not an ECPDS database';
  END IF;
  ALTER TABLE API_EVENT ADD INDEX IF NOT EXISTS apiEventDate (APE_DATE), ALGORITHM=INPLACE, LOCK=NONE;
  ALTER TABLE PRODUCT_STATUS ADD INDEX IF NOT EXISTS productStatusSchedule (PRS_SCHEDULE_TIME), ALGORITHM=INPLACE, LOCK=NONE;
END//
DELIMITER ;

SHOW INDEX FROM API_EVENT WHERE Key_name = 'apiEventDate';
SHOW INDEX FROM PRODUCT_STATUS WHERE Key_name = 'productStatusSchedule';

-- Retired table UPLOAD_HISTORY: run this ONLY after every Master and Monitor runs this release
-- (an older Master still writes to it). Take a backup first; the table is not used anymore.
-- DROP TABLE IF EXISTS UPLOAD_HISTORY;
