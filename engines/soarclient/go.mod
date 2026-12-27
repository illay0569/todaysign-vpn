module soarclient

go 1.25.0

require (
	github.com/getlantern/soar v0.0.0
	golang.org/x/sys v0.45.0
)

require golang.org/x/crypto v0.52.0 // indirect

replace github.com/getlantern/soar => ../soar
