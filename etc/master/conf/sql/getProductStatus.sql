##
## References
##
#menu "ECpdsBase"
#name "getProductStatus"
#group "select"

##
## Variable(s)
##
#prompt "stream;Stream name;%"
#bind "stream;STRING"
#prompt "time;Time value;%"
#bind "time;STRING"
#prompt "type;Time value;%"
#bind "type;STRING"
#prompt "step;Step value;%;long"
#bind "step;LONG"
#prompt "limit;Limit;%;int"
#bind "limit;INTEGER"

##
## Request(s)
##
SELECT *
FROM
  PRODUCT_STATUS PRS
WHERE
  PRS.PRS_STREAM = :stream
  AND PRS.PRS_TIME = :time
  AND PRS.PRS_STEP = :step
  AND (PRS.PRS_TYPE = :type OR PRS.PRS_TYPE IS NULL)
ORDER BY
  PRS_LAST_UPDATE DESC
#if ('$limit' != '-1')
LIMIT :limit
#fi
