// soarclient: minimal SOCKS5 front-end for the Lantern Soar DNS tunnel
// library (Apache-2.0, github.com/getlantern/soar), written for
// Today Sign VPN. Not part of the upstream Soar project.
package main

import (
	"context"
	"crypto/ed25519"
	"encoding/base64"
	"encoding/hex"
	"flag"
	"fmt"
	"io"
	"log"
	"log/slog"
	"net"
	"os"
	"strconv"
	"strings"
	"syscall"
	"time"

	"github.com/getlantern/soar"
	"golang.org/x/sys/unix"
)

var protectPath string

// protectFD hands a socket fd to the Android VpnService protect server
// (same unix-socket protocol MasterDnsVPN uses) so upstream resolver
// traffic bypasses the TUN. No-op when -protect is empty.
func protectFD(fd uintptr) {
	if protectPath == "" {
		return
	}
	c, err := net.Dial("unix", protectPath)
	if err != nil {
		log.Printf("protect: dial %s: %v", protectPath, err)
		return
	}
	defer c.Close()
	uc, ok := c.(*net.UnixConn)
	if !ok {
		return
	}
	raw, err := uc.SyscallConn()
	if err != nil {
		return
	}
	_ = raw.Control(func(cfd uintptr) {
		rights := unix.UnixRights(int(fd))
		if err := unix.Sendmsg(int(cfd), []byte{0x01}, rights, nil, 0); err != nil {
			log.Printf("protect: sendmsg: %v", err)
		}
	})
	_ = c.SetReadDeadline(time.Now().Add(5 * time.Second))
	buf := make([]byte, 1)
	if _, err := c.Read(buf); err != nil || buf[0] != 0x01 {
		log.Printf("protect: not confirmed (err=%v)", err)
	}
}

func protectConn(c net.Conn) {
	type syscallConner interface {
		SyscallConn() (syscall.RawConn, error)
	}
	if sc, ok := c.(syscallConner); ok {
		if raw, err := sc.SyscallConn(); err == nil {
			_ = raw.Control(func(fd uintptr) { protectFD(fd) })
		}
	}
}

func listenPacket(ctx context.Context, network, address string) (net.PacketConn, error) {
	var lc net.ListenConfig
	pc, err := lc.ListenPacket(ctx, network, address)
	if err != nil {
		return nil, err
	}
	if uc, ok := pc.(*net.UDPConn); ok {
		if raw, err := uc.SyscallConn(); err == nil {
			_ = raw.Control(func(fd uintptr) { protectFD(fd) })
		}
	}
	return pc, nil
}

func dialTCP(ctx context.Context, network, address string) (net.Conn, error) {
	d := &net.Dialer{Timeout: 5 * time.Second}
	c, err := d.DialContext(ctx, network, address)
	if err != nil {
		return nil, err
	}
	protectConn(c)
	return c, nil
}

func parseKey(s string) (ed25519.PublicKey, error) {
	s = strings.TrimSpace(s)
	for _, enc := range []*base64.Encoding{
		base64.StdEncoding, base64.RawStdEncoding,
		base64.URLEncoding, base64.RawURLEncoding,
	} {
		if b, err := enc.DecodeString(s); err == nil && len(b) == ed25519.PublicKeySize {
			return ed25519.PublicKey(b), nil
		}
	}
	if b, err := hex.DecodeString(s); err == nil && len(b) == ed25519.PublicKeySize {
		return ed25519.PublicKey(b), nil
	}
	return nil, fmt.Errorf("server public key must be 32 bytes, base64 or hex")
}

func readResolvers(list, file string) []string {
	var out []string
	add := func(v string) {
		v = strings.TrimSpace(v)
		if v == "" || strings.HasPrefix(v, "#") {
			return
		}
		if _, _, err := net.SplitHostPort(v); err != nil {
			v = net.JoinHostPort(v, "53")
		}
		out = append(out, v)
	}
	for _, v := range strings.Split(list, ",") {
		add(v)
	}
	if file != "" {
		if data, err := os.ReadFile(file); err == nil {
			for _, line := range strings.Split(string(data), "\n") {
				add(line)
			}
		} else {
			log.Printf("resolvers file: %v", err)
		}
	}
	return out
}

func main() {
	zone := flag.String("zone", "", "delegated tunnel zone, e.g. t.example.com")
	key := flag.String("key", "", "server Ed25519 public key (base64 or hex)")
	listen := flag.String("listen", "127.0.0.1:18000", "local SOCKS5 listen address")
	resolvers := flag.String("resolvers", "", "comma-separated resolvers")
	resolversFile := flag.String("resolvers-file", "", "file with one resolver per line")
	country := flag.String("country", "", "resolver discovery country code, e.g. IR (enables discovery)")
	flag.StringVar(&protectPath, "protect", "", "fd-protect unix socket path (Android VpnService)")
	flag.Parse()

	if *zone == "" || *key == "" {
		log.Fatal("soarclient: -zone and -key are required")
	}
	pub, err := parseKey(*key)
	if err != nil {
		log.Fatalf("soarclient: %v", err)
	}
	res := readResolvers(*resolvers, *resolversFile)
	cfg := soar.Config{
		Zone:         *zone,
		ServerKey:    pub,
		Resolvers:    res,
		ListenPacket: listenPacket,
		DialTCP:      dialTCP,
		Logger:       slog.New(slog.NewTextHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo})),
	}
	if *country != "" {
		cfg.Discovery = soar.Discovery{Enabled: true, Country: strings.ToUpper(*country)}
	}
	client, err := soar.NewClient(cfg)
	if err != nil {
		log.Fatalf("soarclient: %v", err)
	}
	defer client.Close()

	ln, err := net.Listen("tcp", *listen)
	if err != nil {
		log.Fatalf("soarclient: listen %s: %v", *listen, err)
	}
	log.Printf("soarclient: SOCKS5 on %s, zone %s, %d resolver(s), discovery=%v",
		*listen, *zone, len(res), *country != "")
	for {
		c, err := ln.Accept()
		if err != nil {
			log.Printf("accept: %v", err)
			continue
		}
		go handleSocks(c, client)
	}
}

func handleSocks(c net.Conn, client *soar.Client) {
	defer c.Close()
	_ = c.SetDeadline(time.Now().Add(30 * time.Second))
	buf := make([]byte, 512)
	n, err := io.ReadFull(c, buf[:2])
	if err != nil || n < 2 || buf[0] != 0x05 {
		return
	}
	if _, err := io.ReadFull(c, buf[:int(buf[1])]); err != nil {
		return
	}
	if _, err := c.Write([]byte{0x05, 0x00}); err != nil { // no auth
		return
	}
	if _, err := io.ReadFull(c, buf[:4]); err != nil || buf[0] != 0x05 {
		return
	}
	cmd, atyp := buf[1], buf[3]
	var host string
	switch atyp {
	case 0x01: // IPv4
		if _, err := io.ReadFull(c, buf[:4]); err != nil {
			return
		}
		host = net.IP(buf[:4]).String()
	case 0x03: // domain
		if _, err := io.ReadFull(c, buf[:1]); err != nil {
			return
		}
		l := int(buf[0])
		if _, err := io.ReadFull(c, buf[:l]); err != nil {
			return
		}
		host = string(buf[:l])
	case 0x04: // IPv6
		if _, err := io.ReadFull(c, buf[:16]); err != nil {
			return
		}
		host = net.IP(buf[:16]).String()
	default:
		reply(c, 0x08)
		return
	}
	if _, err := io.ReadFull(c, buf[:2]); err != nil {
		return
	}
	port := int(buf[0])<<8 | int(buf[1])
	if cmd != 0x01 { // CONNECT only; UDP associate unsupported
		reply(c, 0x07)
		return
	}
	addr := net.JoinHostPort(host, strconv.Itoa(port))
	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	remote, err := client.DialContext(ctx, "tcp", addr)
	cancel()
	if err != nil {
		log.Printf("dial %s: %v", addr, err)
		reply(c, 0x05)
		return
	}
	defer remote.Close()
	_ = c.SetDeadline(time.Time{})
	reply(c, 0x00)
	done := make(chan struct{}, 2)
	go func() { _, _ = io.Copy(remote, c); done <- struct{}{} }()
	go func() { _, _ = io.Copy(c, remote); done <- struct{}{} }()
	<-done
}

func reply(c net.Conn, code byte) {
	_, _ = c.Write([]byte{0x05, code, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
}
