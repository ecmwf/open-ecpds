##
## References
##
#menu "ECpdsBase"
#name "getHostsForMap"
#group "select"

##
## Variable(s)
##
#prompt "label;Label;%"
#bind "label;STRING"
#prompt "filter;Filter;%"
#bind "filter;STRING"
#prompt "network;Network Code;%"
#bind "network;STRING"
#prompt "type;Type;%"
#bind "type;STRING"
#prompt "id;Id;%"
#bind "id;FRAGMENT"
#prompt "login;Login;%"
#bind "login;FRAGMENT"
#prompt "nickname;Nickname;%"
#bind "nickname;FRAGMENT"
#prompt "comment;Comment;%"
#bind "comment;FRAGMENT"
#prompt "options;Options;%"
#bind "options;FRAGMENT"
#prompt "dir;Dir;%"
#bind "dir;FRAGMENT"
#prompt "hostname;Hostname;%"
#bind "hostname;FRAGMENT"
#prompt "enabled;Enabled;%"
#bind "enabled;FRAGMENT"
#prompt "method;TransferMethod;%"
#bind "method;FRAGMENT"
#prompt "email;UserEmail;%"
#bind "email;FRAGMENT"
#prompt "password;Password;%"
#bind "password;FRAGMENT"

##
## Request(s)
##
SELECT
  HOS_NAME,HOS_NICKNAME,HOS_HOST,HOS_TYPE,HOS_ACTIVE,HOS_NETWORK_NAME,TME_NAME,HOS_COMMENT,HOS_AUTOMATIC_LOCATION,HLO_LATITUDE,HLO_LONGITUDE,HLO_IP
FROM
  HOST
  LEFT JOIN HOST_LOCATION ON HOST.HLO_ID = HOST_LOCATION.HLO_ID
WHERE
	1 = 1
#if ('$label' != 'All')
	AND HOS_NETWORK_CODE = :label
#fi
#if ('$filter' != 'All')
	AND HOS_FILTER_NAME = :filter
#fi
#if ('$network' != 'All')
	AND TRG_NAME = :network
#fi
#if ('$type' != 'All')
	AND HOS_TYPE = :type
#fi
	:id
	:login
	:nickname
	:comment
	:options
	:dir
	:hostname
	:enabled
	:method
	:email
	:password
ORDER BY HOS_NAME ASC
