##
## References
##
#menu "ECpdsBase"
#name "setProductMetadata"
#group "update"

##
## Variable(s)
##
#prompt "product;Product name;;"
#bind "product;STRING"
#prompt "type;Product type (empty = all types);;"
#bind "type;STRING"
#prompt "description;Description text;;"
#bind "description;STRING"
#prompt "tips;Tips text;;"
#bind "tips;STRING"
#prompt "groupTimes;Group all cycles/times into one page (0 or 1);;"
#bind "groupTimes;BOOLEAN"
#prompt "delayNotification;Show in the Delay Notification matrix (0 or 1);;"
#bind "delayNotification;BOOLEAN"

##
## Request(s)
##
INSERT INTO PRODUCT_METADATA (PRM_PRODUCT, PRM_TYPE, PRM_DESCRIPTION, PRM_TIPS, PRM_GROUP_TIMES, PRM_DELAY_NOTIFICATION,
 PRM_UPDATED_AT)
 VALUES (:product, :type, :description, :tips, :groupTimes, :delayNotification, NOW())
 ON DUPLICATE KEY UPDATE PRM_DESCRIPTION=VALUES(PRM_DESCRIPTION), PRM_TIPS=VALUES(PRM_TIPS),
 PRM_GROUP_TIMES=VALUES(PRM_GROUP_TIMES),
 PRM_DELAY_NOTIFICATION=VALUES(PRM_DELAY_NOTIFICATION), PRM_UPDATED_AT=NOW()
