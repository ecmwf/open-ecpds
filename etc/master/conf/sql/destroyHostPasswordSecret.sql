#menu "ECpdsBase"
#name "destroyHostPasswordSecret"
#group "update"
#timeout "5"
#prompt "reference;Reference;;"
#bind "reference;STRING"
UPDATE HOST_PASSWORD_SECRET SET HPS_CIPHERTEXT=NULL,HPS_DESTROYED=1 WHERE HPS_REF=:reference
