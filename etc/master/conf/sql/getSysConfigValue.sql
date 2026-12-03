##
## References
##
#menu "ECpdsBase"
#name "getSysConfigValue"
#group "select"

##
## Variable(s)
##
#prompt "group;Configuration group;;"
#bind "group;STRING"
#prompt "name;Parameter name;;"
#bind "name;STRING"

##
## Request(s)
##
SELECT SCF_PARAM_VALUE FROM SYS_CONFIG
 WHERE SCF_GROUP=:group AND SCF_PARAM_NAME=:name
