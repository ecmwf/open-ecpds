##
## References
##
#menu "ECpdsBase"
#name "upsertAiApiTraffic"
#group "update"

##
## Variable(s)
##
#prompt "user;Web user name;"
#bind "user;STRING"
#prompt "time;Hour bucket timestamp;"
#bind "time;TIMESTAMP"
#prompt "calls;Number of calls;0"
#bind "calls;LONG"
#prompt "errors;Number of failed calls;0"
#bind "errors;LONG"
#prompt "limited;Number of calls refused by a limit;0"
#bind "limited;LONG"
#prompt "duration;Time spent in ms;0"
#bind "duration;LONG"

##
## Request(s)
##
INSERT INTO AI_API_TRAFFIC
  (AAT_USER, AAT_TIME, AAT_CALLS, AAT_ERRORS, AAT_LIMITED, AAT_DURATION)
VALUES
  (:user, :time, :calls, :errors, :limited, :duration)
ON DUPLICATE KEY UPDATE
  AAT_CALLS    = AAT_CALLS    + :calls,
  AAT_ERRORS   = AAT_ERRORS   + :errors,
  AAT_LIMITED  = AAT_LIMITED  + :limited,
  AAT_DURATION = AAT_DURATION + :duration
