#menu "ECpdsBase"
#name "insertHostPasswordSecret"
#group "update"
#timeout "5"
#prompt "reference;Reference;;"
#bind "reference;STRING"
#prompt "secret;Secret;;"
#bind "secret;STRING"
INSERT INTO HOST_PASSWORD_SECRET (HPS_REF,HPS_CIPHERTEXT,HPS_DESTROYED)
SELECT HPR_REF,:secret,0 FROM HOST_PASSWORD_ROTATION
WHERE HPR_REF=:reference AND HPR_STATE='STAGING'
