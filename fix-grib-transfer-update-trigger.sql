-- Back up the database and stop all application writers before running.
-- On Galera, run once on a healthy synced node with TOI enabled.
-- DDL commits implicitly; investigate any failure before restarting writers.
USE ecpds;
DELIMITER //
CREATE OR REPLACE TRIGGER `grib_transfer_update_guard` AFTER UPDATE ON `DATA_TRANSFER` FOR EACH ROW
BEGIN
  DECLARE reserved smallint DEFAULT 1;
  IF (NOT (BINARY OLD.DAT_TARGET <=> BINARY NEW.DAT_TARGET)
        OR NOT (BINARY OLD.DES_NAME <=> BINARY NEW.DES_NAME))
      AND NEW.DAT_TARGET LIKE '%.index' THEN
    SELECT GDS_ENABLED INTO reserved FROM GRIB_DESTINATION WHERE DES_NAME=NEW.DES_NAME LOCK IN SHARE MODE;
    IF reserved=1 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='GRIB index namespace is reserved';
    END IF;
  END IF;
END//
DELIMITER ;
