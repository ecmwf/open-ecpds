#menu "ECpdsBase"
#name "getOperationalDeliveryTraces"
#group "select"
#timeout "10"
#prompt "destination;Authorized destination;;"
#prompt "from;Inclusive start of the window in milliseconds;;"
#prompt "until;Exclusive end of the window in milliseconds;;"
#prompt "host;Host name, empty for every host;;"
#prompt "transferId;Data transfer identifier, 0 for every transfer;;"
#bind "destination;STRING"
#bind "from;LONG"
#bind "until;LONG"
#bind "host;STRING"
#bind "transferId;LONG"
## The most recent delivery traces of a destination (what the transfer modules reported about the attempts), newest
## first, at most 10 (the text of a trace is bounded to a few KB).
SELECT T.TRT_ID,T.DAT_ID,T.TRT_TIME,T.TRT_PROTOCOL,T.TRT_ERROR,T.TRS_NAME,H.HOS_NICKNAME,T.TRT_TEXT
FROM TRANSFER_TRACE T LEFT JOIN HOST H ON H.HOS_NAME=T.HOS_NAME
WHERE T.DES_NAME=:destination AND T.TRT_TIME>=:from AND T.TRT_TIME<:until AND (:host='' OR H.HOS_NICKNAME=:host)
  AND (:transferId=0 OR T.DAT_ID=:transferId)
ORDER BY T.TRT_TIME DESC
LIMIT 10
