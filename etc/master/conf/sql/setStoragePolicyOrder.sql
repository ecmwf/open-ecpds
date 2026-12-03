##
## References
##
#menu "ECpdsBase"
#name "setStoragePolicyOrder"
#group "update"

##
## Variable(s)
##
#prompt "name;Name;;"
#bind "name;STRING"
#prompt "order;Order;;"
#bind "order;INTEGER"
##
## Request(s)
##
UPDATE STORAGE_POLICY SET SPO_ORDER=:order WHERE SPO_NAME=:name
