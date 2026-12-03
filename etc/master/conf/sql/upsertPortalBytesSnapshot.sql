##
## References
##
#menu "ECpdsBase"
#name "upsertPortalBytesSnapshot"
#group "update"

##
## Variable(s)
##
#prompt "user;User name;"
#bind "user;STRING"
#prompt "minute;Minute bucket timestamp;"
#bind "minute;STRING"
#prompt "uploadBytes;Upload bytes;0"
#bind "uploadBytes;INTEGER"
#prompt "downloadBytes;Download bytes;0"
#bind "downloadBytes;INTEGER"

##
## Request(s)
##
INSERT INTO PORTAL_BYTES_SNAPSHOT
  (PBS_USER, PBS_MINUTE, PBS_UPLOAD_BYTES, PBS_DOWNLOAD_BYTES)
VALUES
  (:user, :minute, :uploadBytes, :downloadBytes)
ON DUPLICATE KEY UPDATE
  PBS_UPLOAD_BYTES   = PBS_UPLOAD_BYTES   + :uploadBytes,
  PBS_DOWNLOAD_BYTES = PBS_DOWNLOAD_BYTES + :downloadBytes
