#menu "ECpdsBase"
#name "gribSnapshotEnabled"
#group "select"
SELECT DES_NAME FROM GRIB_DESTINATION WHERE GDS_ENABLED=1 LIMIT 1
