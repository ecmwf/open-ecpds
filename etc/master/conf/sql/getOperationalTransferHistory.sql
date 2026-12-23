#menu "ECpdsBase"
#name "getOperationalTransferHistory"
#group "select"
#timeout "3"
#prompt "destination;Authorized destination;;"
#prompt "transfer;Transfer identifier;;"
#prompt "limit;Maximum rows;;"
#bind "destination;STRING"
#bind "transfer;LONG"
#bind "limit;INTEGER"
SELECT R.TRH_TIME,R.STA_CODE,R.TRH_SENT,R.TRH_ERROR,R.TRH_COMMENT,R.TRH_USER_STATUS,R.TRS_NAME,H.HOS_NICKNAME
FROM TRANSFER_HISTORY R LEFT JOIN HOST H ON H.HOS_NAME=R.HOS_NAME
WHERE R.DAT_ID=:transfer AND (R.DES_NAME=:destination OR R.DES_NAME IS NULL)
ORDER BY R.TRH_TIME DESC,R.TRH_ID DESC
LIMIT :limit
