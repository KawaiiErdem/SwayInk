//go:build windows

package main

import (
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"syscall"
)

func resolveJavaExecutable(baseDir string) string {
	candidates := []string{
		filepath.Join(baseDir, "runtime", "bin", "javaw.exe"),
		filepath.Join(baseDir, "runtime", "bin", "java.exe"),
	}
	for _, candidate := range candidates {
		if info, err := os.Stat(candidate); err == nil && !info.IsDir() {
			return candidate
		}
	}
	return "javaw.exe"
}

func writeErrorLog(baseDir string, msg string) {
	logPath := filepath.Join(baseDir, "swayink-launch.log")
	_ = os.WriteFile(logPath, []byte(msg+"\n"), 0o644)
}

func main() {
	exePath, err := os.Executable()
	if err != nil {
		os.Exit(1)
	}
	baseDir := filepath.Dir(exePath)
	jarPath := filepath.Join(baseDir, "app", "SwayInk-windows-x64-1.2.1.jar")
	if _, err := os.Stat(jarPath); err != nil {
		writeErrorLog(baseDir, fmt.Sprintf("Missing jar file: %s (%v)", jarPath, err))
		os.Exit(1)
	}

	javaExe := resolveJavaExecutable(baseDir)
	args := []string{
		"-Dfile.encoding=UTF-8",
		"-Xms128m",
		"-Xmx2048m",
		"-jar",
		jarPath,
	}
	if len(os.Args) > 1 {
		args = append(args, os.Args[1:]...)
	}

	cmd := exec.Command(javaExe, args...)
	cmd.Dir = baseDir
	cmd.SysProcAttr = &syscall.SysProcAttr{
		HideWindow: true,
	}

	if err := cmd.Start(); err != nil {
		writeErrorLog(baseDir, fmt.Sprintf("Failed to launch %s: %v", javaExe, err))
		os.Exit(1)
	}
	if err := cmd.Wait(); err != nil {
		writeErrorLog(baseDir, fmt.Sprintf("Application exited with error: %v", err))
		os.Exit(1)
	}
}
