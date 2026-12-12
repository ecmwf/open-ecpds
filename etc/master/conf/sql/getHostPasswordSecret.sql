#menu "ECpdsBase"
#name "getHostPasswordSecret"
#group "select"
#timeout "5"
#prompt "reference;Reference;;"
#bind "reference;STRING"
SELECT HPS_CIPHERTEXT,HPS_DESTROYED FROM HOST_PASSWORD_SECRET WHERE HPS_REF=:reference
