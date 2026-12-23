##
## References
##
#menu "ECpdsBase"
#name "purgeDataBase"
#group "update"

##
## Variable(s)
##
#prompt "currentTimeMillis;Current Time in Milliseconds;;long"
#bind "currentTimeMillis;LONG"
#prompt "currentTime;Current time;%;java.sql.Timestamp"
#prompt "purgeDate;Purge date;%;java.sql.Date"
#prompt "purgeTime;Purge time;%;java.sql.Time"
##
## These values are currently not used in this sql script but
## could be useful (e.g. if we cannot rely on the current
## time in the database).

##
## Request(s)
##

## Aggregate statistics FIRST, before any deletions, to avoid missing rows
## that may be deleted further down in this script.

## Compute the bandwidth per destination (skip any destination already recorded to avoid duplicates)
INSERT INTO BANDWIDTH SELECT
  dt.DES_NAME,
  DATE_FORMAT(FROM_UNIXTIME(dt.DAT_START_TIME/1000),'%Y-%m-%d') AS BAN_DATE,
  SUM(dt.DAT_SENT) AS BAN_BYTES,
  SUM(dt.DAT_DURATION) AS BAN_DURATION,
  COUNT(*) AS BAN_FILES
FROM
  DATA_TRANSFER dt
WHERE
  FROM_UNIXTIME(dt.DAT_START_TIME/1000,'%Y-%m-%d') = DATE_FORMAT(DATE(NOW()-INTERVAL 1 DAY), "%Y-%m-%d")
  AND dt.STA_CODE = 'DONE'
  AND NOT EXISTS (
    SELECT 1 FROM BANDWIDTH
    WHERE DES_NAME = dt.DES_NAME
    AND BAN_DATE = DATE_FORMAT(DATE(NOW()-INTERVAL 1 DAY), '%Y-%m-%d')
  )
GROUP BY
  BAN_DATE,
  dt.DES_NAME;

## Aggregate portal traffic into PORTAL_TRAFFIC_DAILY for yesterday (skip if already done)
INSERT INTO PORTAL_TRAFFIC_DAILY
  (PTD_USER, PTD_DATE, PTD_CONNECTIONS, PTD_DENIALS, PTD_BYTES_IN, PTD_BYTES_OUT, PTD_DURATION_IN, PTD_DURATION_OUT)
SELECT
  PTR_USER,
  DATE(PTR_TIME),
  SUM(PTR_CONNECTIONS),
  SUM(PTR_DENIALS),
  SUM(PTR_BYTES_IN),
  SUM(PTR_BYTES_OUT),
  SUM(PTR_DURATION_IN),
  SUM(PTR_DURATION_OUT)
FROM PORTAL_TRAFFIC
WHERE
  (SELECT COUNT(*) FROM PORTAL_TRAFFIC_DAILY WHERE PTD_DATE = DATE(NOW()-INTERVAL 1 DAY)) = 0
  AND DATE(PTR_TIME) = DATE(NOW()-INTERVAL 1 DAY)
GROUP BY
  PTR_USER, DATE(PTR_TIME);

CHUNK 1000 UPDATE DATA_TRANSFER SET DAT_DELETED = '1'
  WHERE DAT_ID IN (
    SELECT DAT_ID FROM DATA_TRANSFER
    WHERE NOT DAT_DELETED<>0
    AND NOT STA_CODE = 'EXEC'
    AND DAT_EXPIRY_TIME < :currentTimeMillis
);

CHUNK 1000 UPDATE DATA_TRANSFER SET DAT_DELETED = '1'
  WHERE DAT_ID IN (
    SELECT DAT_ID FROM DATA_TRANSFER DAT, DATA_FILE DAF
    WHERE DAT.DAF_ID = DAF.DAF_ID
    AND NOT DAT_DELETED<>0
	AND DAF_DELETED<>0
);

CHUNK 1000 UPDATE INCOMING_HISTORY SET DAT_ID = NULL
  WHERE INH_ID IN (
    SELECT INH_ID FROM INCOMING_HISTORY INH, DATA_TRANSFER DAT
    WHERE INH.DAT_ID = DAT.DAT_ID
	AND DAT_DELETED<>0
);

CHUNK 1000 UPDATE DATA_FILE SET DAF_DELETED = '1'
  WHERE DAF_ID IN (
    SELECT DAF_ID FROM DATA_FILE
    WHERE NOT DAF_DELETED<>0
    AND DAF_ARRIVED_TIME < :currentTimeMillis
    AND NOT DAF_ID IN (
      SELECT DAF_ID
      FROM DATA_TRANSFER
      WHERE NOT DAT_DELETED<>0)
);

##
## Delete the TransferHistory which have an
## expiration date which is less than one
## hour (acquisition) or which are more
## than 7 days after being queued (the interface
## only shows the last 7 days)
##
CHUNK 1000 DELETE FROM TRANSFER_HISTORY
  WHERE TRH_ID IN (
    SELECT TRH_ID FROM TRANSFER_HISTORY TRH, DATA_TRANSFER DAT
	WHERE TRH.DAT_ID = DAT.DAT_ID
	AND DAT_DELETED<>0
    AND ((DAT_EXPIRY_TIME - DAT_SCHEDULED_TIME) < (60*60*1000)
      OR (:currentTimeMillis - DAT_QUEUE_TIME) > (7*24*60*60*1000))
);

#ANALYZE TABLE TRANSFER_HISTORY PERSISTENT FOR ALL;

## Remove PORTAL_TRAFFIC rows older than 7 days (daily aggregates kept in PORTAL_TRAFFIC_DAILY)
LOOP 1000 DELETE FROM PORTAL_TRAFFIC
WHERE PTR_TIME < DATE_FORMAT(DATE(NOW() - INTERVAL 7 DAY), '%Y-%m-%d 00:00:00')
LIMIT 1000;

## Remove API_EVENT rows (access checks of the API clients) older than 14 days (same
## retention as the web user events: the audit logs keep 14 days)
LOOP 1000 DELETE FROM API_EVENT
WHERE APE_DATE < :currentTimeMillis - 14*24*60*60*1000
LIMIT 1000;

## Remove the delivery traces (what the transfer modules reported about the attempts) older than 14 days.
LOOP 1000 DELETE FROM TRANSFER_TRACE
WHERE TRT_TIME < :currentTimeMillis - 14*24*60*60*1000
LIMIT 1000;

## Remove MQTT activity at its configured expiry, including inactive Masters' history.
LOOP 1000 DELETE FROM MQTT_ACTIVITY
WHERE MQA_EXPIRES_AT < :currentTimeMillis
LIMIT 1000;

##
## Delete the Publication entries which are
## associated to an expired data transfer
##
CHUNK 1000 DELETE FROM PUBLICATION
  WHERE PUB_ID IN (
    SELECT PUB_ID FROM PUBLICATION PUB, DATA_TRANSFER DAT
	WHERE PUB.DAT_ID = DAT.DAT_ID
    AND DAT_DELETED<>0
    AND ((DAT_EXPIRY_TIME - DAT_SCHEDULED_TIME) < (60*60*1000)
      OR (:currentTimeMillis - DAT_QUEUE_TIME) > (7*24*60*60*1000))
);

#ANALYZE TABLE PUBLICATION PERSISTENT FOR ALL;

##
## Delete the DataTransfers which have an
## expiration date which is less than one
## hour (acquisition) or which are more
## than 1 week after being queued
## (the acquisition might keep track of
## files for at least 3 weeks).
##
## First remove any TRANSFER_STATISTICS rows referencing the same
## DATA_TRANSFER rows (foreign key constraint added with TRANSFER_STATISTICS).
##
CHUNK 1000 DELETE FROM TRANSFER_STATISTICS
  WHERE DAT_ID IN (
    SELECT DAT_ID FROM DATA_TRANSFER
    WHERE (DAT_DELETED<>0)
    AND ((DAT_EXPIRY_TIME - DAT_SCHEDULED_TIME) < (60*60*1000)
      OR (:currentTimeMillis - DAT_QUEUE_TIME) > (7*24*60*60*1000))
    AND NOT DAT_ID IN (SELECT DAT_ID FROM TRANSFER_HISTORY)
);

CHUNK 1000 DELETE FROM DATA_TRANSFER
  WHERE DAT_ID IN (
    SELECT DAT_ID FROM DATA_TRANSFER
    WHERE (DAT_DELETED<>0)
    AND ((DAT_EXPIRY_TIME - DAT_SCHEDULED_TIME) < (60*60*1000)
      OR (:currentTimeMillis - DAT_QUEUE_TIME) > (7*24*60*60*1000))
    AND NOT DAT_ID IN (SELECT DAT_ID FROM TRANSFER_HISTORY)
);

#ANALYZE TABLE DATA_TRANSFER PERSISTENT FOR ALL;

CHUNK 1000 DELETE FROM METADATA_VALUE
  WHERE DAF_ID IN (
    SELECT DAF_ID FROM DATA_FILE
    WHERE DAF_REMOVED
    AND NOT (DAF_ID IN (
      SELECT DAF_ID
      FROM DATA_TRANSFER))
);

#ANALYZE TABLE METADATA_VALUE PERSISTENT FOR ALL;

CHUNK 1000 DELETE FROM DATA_FILE
  WHERE DAF_ID IN (
    SELECT DAF_ID FROM DATA_FILE
    WHERE DAF_REMOVED
    AND NOT (DAF_ID IN (
      SELECT DAF_ID
      FROM DATA_TRANSFER))
    AND NOT (DAF_ID IN (
      SELECT DAF_ID
      FROM METADATA_VALUE))
);

#ANALYZE TABLE DATA_FILE PERSISTENT FOR ALL;

CHUNK 1000 DELETE FROM MONITORING_VALUE
  WHERE MOV_ID IN (
    SELECT MOV_ID FROM MONITORING_VALUE
    WHERE MOV_ID < ((SELECT MAX(MOV_ID) FROM MONITORING_VALUE) - 1000)
    AND (SELECT COUNT(*) FROM DATA_TRANSFER DT WHERE DT.MOV_ID = MONITORING_VALUE.MOV_ID) = 0
    AND (SELECT COUNT(*) FROM DATA_FILE DF WHERE DF.MOV_ID = MONITORING_VALUE.MOV_ID) = 0
);

#ANALYZE TABLE MONITORING_VALUE PERSISTENT FOR ALL;

## Delete the web user events older than 14 days (audit log, same retention as the API events).
##
CHUNK 1000 DELETE FROM EVENT
  WHERE EVE_ID IN (
    SELECT EVE_ID FROM EVENT
    WHERE DATE_SUB(CURDATE(),INTERVAL 14 DAY) > EVE_DATE
);

#ANALYZE TABLE EVENT PERSISTENT FOR ALL;

CHUNK 1000 DELETE FROM ACTIVITY
  WHERE ACT_ID IN (
    SELECT ACT_ID FROM ACTIVITY
    WHERE NOT (EXISTS (SELECT * FROM EVENT WHERE EVENT.ACT_ID = ACTIVITY.ACT_ID))
);

#ANALYZE TABLE ACTIVITY PERSISTENT FOR ALL;


## Delete all the incoming history (data events) which are more than 14 days old (same
## retention as the other event logs: web user events and API events).
CHUNK 1000 DELETE FROM INCOMING_HISTORY
  WHERE INH_ID IN (
    SELECT INH_ID FROM INCOMING_HISTORY
    WHERE INH_SCHEDULED_TIME < (:currentTimeMillis-(14*60*60*24*1000))
);

#ANALYZE TABLE INCOMING_HISTORY PERSISTENT FOR ALL;

## Delete all the product status which are
## more than 2 weeks old.
CHUNK 1000 DELETE FROM PRODUCT_STATUS
  WHERE PRS_ID IN (
    SELECT PRS_ID FROM PRODUCT_STATUS
    WHERE PRS_LAST_UPDATE < (:currentTimeMillis-(14*60*60*24*1000))
);

#ANALYZE TABLE PRODUCT_STATUS PERSISTENT FOR ALL;

## Delete all SCHEDULER_VALUE which are not linked to any Destination
CHUNK 1000 DELETE FROM SCHEDULER_VALUE
  WHERE SCV_ID IN (
	SELECT SCV_ID FROM SCHEDULER_VALUE
    WHERE NOT SCV_ID in (SELECT SCV_ID from DESTINATION)
);

## Delete all HOST_OUTPUT which are not linked to any HOST
CHUNK 1000 DELETE FROM HOST_OUTPUT
  WHERE HOU_ID IN (
    SELECT HOU_ID FROM HOST_OUTPUT
    WHERE NOT HOU_ID in (SELECT HOU_ID from HOST)
);

## Delete all HOST_STATS which are not linked to any HOST
CHUNK 1000 DELETE FROM HOST_STATS
  WHERE HST_ID IN (
    SELECT HST_ID FROM HOST_STATS
    WHERE NOT HST_ID in (SELECT HST_ID from HOST)
);

## Delete all HOST_LOCATION which are not linked to any HOST
CHUNK 1000 DELETE FROM HOST_LOCATION
  WHERE HLO_ID IN (
    SELECT HLO_ID FROM HOST_LOCATION
    WHERE NOT HLO_ID in (SELECT HLO_ID from HOST)
);

## Delete all PUBLICATION which have been already processed
CHUNK 1000 DELETE FROM PUBLICATION
  WHERE PUB_ID IN (
    SELECT PUB_ID FROM PUBLICATION
    WHERE PUB_DONE <> 0
);

## Delete all BANDWIDTH which are not linked to any DESTINATION
CHUNK 1000 DELETE FROM BANDWIDTH
  WHERE DES_NAME IN (
    SELECT DES_NAME FROM BANDWIDTH
    WHERE NOT DES_NAME in (SELECT DES_NAME from DESTINATION)
);
