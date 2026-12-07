#menu "ECpdsBase"
#name "gribDestinationSetEnabled"
#group "update"
#prompt "destination;Destination;;"
#prompt "enabled;Enabled;;"
#bind "destination;STRING"
#bind "enabled;INTEGER"
UPDATE GRIB_DESTINATION SET GDS_ENABLED=:enabled WHERE DES_NAME=:destination
