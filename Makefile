.DEFAULT_GOAL := help

GRADLE := ./gradlew
PLUGIN_ID := resource-path-navigator
JETBRAINS_DATA_DIR := $(if $(XDG_DATA_HOME),$(XDG_DATA_HOME),$(HOME)/.local/share)/JetBrains
IDEA_PLUGINS_DIR ?= $(shell find "$(JETBRAINS_DATA_DIR)" -mindepth 1 -maxdepth 1 -type d -name 'IntelliJIdea*' 2>/dev/null | sort -V | tail -n 1)
IDEA_LAUNCHER ?= $(shell find "$(JETBRAINS_DATA_DIR)/Toolbox/apps" -type f -path '*/bin/idea' -print 2>/dev/null | head -n 1)
PLUGIN_ARCHIVE = $(shell find build/distributions -maxdepth 1 -type f -name '$(PLUGIN_ID)-*.zip' -printf '%T@ %p\n' 2>/dev/null | sort -n | tail -n 1 | cut -d' ' -f2-)

.PHONY: help build test package install run clean

help:
	@printf '%s\n' \
		'Comandos disponíveis:' \
		'  make build    Compila e valida o projeto' \
		'  make test     Executa os testes' \
		'  make package  Gera a distribuição instalável do plugin' \
		'  make install  Compila, instala e reinicia o IntelliJ IDEA se necessário' \
		'  make run      Abre uma IDE de desenvolvimento com o plugin' \
		'  make clean    Remove os artefatos gerados'

build:
	$(GRADLE) build

test:
	$(GRADLE) test

package:
	$(GRADLE) buildPlugin

install: package
	@test -n "$(IDEA_PLUGINS_DIR)" || (printf '%s\n' 'IntelliJ IDEA não encontrado. Informe IDEA_PLUGINS_DIR=/caminho/do/diretorio/de/plugins.' >&2; exit 1)
	@test -d "$(IDEA_PLUGINS_DIR)" || (printf 'Diretório do IntelliJ IDEA inexistente: %s\n' "$(IDEA_PLUGINS_DIR)" >&2; exit 1)
	@test -x "$(IDEA_LAUNCHER)" || (printf '%s\n' 'Launcher do IntelliJ IDEA não encontrado. Informe IDEA_LAUNCHER=/caminho/para/bin/idea.' >&2; exit 1)
	@test -n "$(PLUGIN_ARCHIVE)" || (printf '%s\n' 'Distribuição do plugin não encontrada.' >&2; exit 1)
	@idea_pids="$$(ps -eo pid=,args= | awk -v launcher='$(IDEA_LAUNCHER)' '$$2 == launcher { print $$1 }')"; \
	was_running=0; \
	if [ -n "$$idea_pids" ]; then \
		was_running=1; \
		printf 'Encerrando IntelliJ IDEA (PID(s): %s)...\n' "$$(printf '%s' "$$idea_pids" | tr '\n' ' ')"; \
		kill -TERM $$idea_pids; \
		for attempt in $$(seq 1 300); do \
			alive=0; \
			for idea_pid in $$idea_pids; do \
				if kill -0 "$$idea_pid" 2>/dev/null; then alive=1; fi; \
			done; \
			if [ "$$alive" -eq 0 ]; then break; fi; \
			sleep 0.1; \
		done; \
		if [ "$$alive" -ne 0 ]; then \
			printf '%s\n' 'O IntelliJ IDEA não encerrou em 30 segundos; instalação cancelada.' >&2; \
			exit 1; \
		fi; \
	fi; \
	rm -rf -- "$(IDEA_PLUGINS_DIR)/$(PLUGIN_ID)"; \
	unzip -q "$(PLUGIN_ARCHIVE)" -d "$(IDEA_PLUGINS_DIR)"; \
	printf 'Plugin instalado em %s/%s.\n' "$(IDEA_PLUGINS_DIR)" "$(PLUGIN_ID)"; \
	if [ "$$was_running" -eq 1 ]; then \
		nohup "$(IDEA_LAUNCHER)" >/dev/null 2>&1 & \
		printf '%s\n' 'IntelliJ IDEA reiniciado.'; \
	fi

run:
	$(GRADLE) runIde

clean:
	$(GRADLE) clean
