##
## References
##
#menu "ECpdsBase"
#name "getDestinationAliases"
#group "query"

##
## Variable(s)
##
#prompt "destination;Which host;%"
#bind "destination;STRING"
#prompt "mode;Which host;%;%|aliases|aliasedFrom"
#prompt "expected;Which class;%;%|Destination|Alias"

##
## Request(s)
##

#if ('$expected' == 'Destination')
SELECT D.*
#fi
#if ('$expected' == 'Alias')
SELECT A.*
#fi
FROM
  DESTINATION D, ALIAS A
WHERE
#if ('$mode' == 'aliases')
	A.ALI_DES_NAME = :destination
	AND A.DES_NAME = D.DES_NAME
#fi
#if ('$mode' == 'aliasedFrom')
	A.DES_NAME = :destination
	AND A.ALI_DES_NAME = D.DES_NAME
#fi
