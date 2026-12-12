#menu "ECpdsBase"
#name "lockHostPasswordGrantVisibility"
#group "select"
#timeout "5"
SELECT ID FROM HOST_PASSWORD_GRANT_LOCK WHERE ID=1 FOR UPDATE
