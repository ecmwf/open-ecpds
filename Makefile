#
# Makefile for setting up and using a development container for the OpenECPDS application.
# This file provides commands to:
# - Create and log in to the development container.
# - When executed inside the development container, compile the Java sources, 
#   build JAR files, create RPM packages, and generate Docker images.
#
# (c) Copyright ECMWF 2019-2024 - Laurent Gougeon (syi@ecmwf.int)
#

# Use bash by default
SHELL=/bin/bash

# Define variables for paths and container names
PROJECT_NAME := $(shell basename "$(CURDIR)")
WORKSPACE := $(shell cd .. && pwd)
DOCKER_HOST_WORKSPACE ?= $(CURDIR)
DOCKER_HOST_OS ?= $(shell uname -s)
DOCKER_GUEST_OS := $(shell uname -s)
# Target arch for the dev container (defaults to the host's native arch).
# Override to run a second, side-by-side dev container for another arch, e.g.:
#   make dev ARCH=arm64
# Requires QEMU/binfmt emulation (or Docker Desktop's built-in support) when
# ARCH differs from the host's native arch.
NATIVE_ARCH := $(shell uname -m | sed 's/x86_64/amd64/;s/aarch64/arm64/')
ARCH ?= $(NATIVE_ARCH)
IMAGE_NAME := open-ecpds/dev:$(ARCH)
CONTAINER_NAME := open-ecpds-dev-$(ARCH)
WORKDIR := /workspaces/$(PROJECT_NAME)
DB_DATA_DIR := run/var/lib/ecpds/database
DOCS_HOST ?= 0.0.0.0
DOCS_PORT ?= 8000
# Host-side port published for the docs preview. Kept at DOCS_PORT for the
# native-arch container; offset by one for any other ARCH so a second,
# alternative-arch dev container can run at the same time without a port
# clash. Override explicitly (e.g. HOST_DOCS_PORT=8010) if you need something
# else (for instance, running a 3rd container for the same non-native arch).
HOST_DOCS_PORT ?= $(shell if [ "$(ARCH)" = "$(NATIVE_ARCH)" ]; then echo $(DOCS_PORT); else echo $$(($(DOCS_PORT) + 1)); fi)
MONITOR_UI_HOST ?= ecpds-mover
MONITOR_UI_PORT ?= 8443
JAVADOC_SRC := ecpds-core/target/site/apidocs
SITE_DIR    := site
MONITOR_DOCS_DIR := etc/monitor/htdocs/docs
# Include the MCP runtime (personal access tokens) in Monitor/standalone images.
# It is built in by default; set MCP=false to leave it out.
MCP ?= true
ASSISTANT ?= false
FDB_IMAGE ?= open-ecpds/fdb:5.25.3
MCP_MAVEN_PROFILE = $(if $(filter true,$(MCP) $(ASSISTANT)),-Pmcp-build,) $(if $(filter true,$(ASSISTANT)),-Passistant-build,)

# Extract the tag number from the Maven file
VERSION=$(shell grep '<revision>' pom.xml | head -n 1 | sed 's/.*>\(.*\)<.*/\1/')
BUILD=$(shell grep '<build.number>' pom.xml | head -n 1 | sed 's/.*>\(.*\)<.*/\1/')
TAG="$(VERSION)-$(BUILD)"

# Define color codes
GREEN := \033[32m
RED := \033[31m
RESET := \033[0m

# Detect container manager (Docker or Podman)
DOCKER ?= $(shell if command -v podman >/dev/null 2>&1; then echo podman; else echo docker; fi)
BUILD_OPTS := $(if $(filter podman,$(notdir $(DOCKER))),--format docker --cap-add all,)

# Default target
.PHONY: help
help: ## Show this help message
	@if [ -n "$(IN_DEV_CONTAINER)" ]; then ctx="inside"; else ctx="outside"; fi; \
	awk -v ctx="$$ctx" \
	    -v green="\033[32m" -v dim="\033[2m" -v cyan="\033[36m" -v reset="\033[0m" \
	'BEGIN { FS = ":.*?## " } \
	/^[a-zA-Z_-]+:.*?## / { \
	    desc = $$2; \
	    if (ctx == "inside") { \
	        gsub(/\(\*\*\)/, green "(**)" reset, desc); \
	        gsub(/\(\*\)/,   dim   "(*)"  reset, desc); \
	    } else { \
	        gsub(/\(\*\)/,   green "(*)"  reset, desc); \
	        gsub(/\(\*\*\)/, dim   "(**)" reset, desc); \
	    } \
	    gsub(/\(~\)/, green "(~)" reset, desc); \
	    printf cyan "%-20s" reset " %s\n", $$1, desc; \
	}' $(MAKEFILE_LIST); \
	printf "\n"; \
	if [ "$$ctx" = "inside" ]; then \
	    printf "  \033[32m(**)\033[0m runnable now (inside dev container)    \033[2m(*)\033[0m  outside only\n"; \
	else \
	    printf "  \033[32m(*)\033[0m  runnable now (outside dev container)   \033[2m(**)\033[0m inside only\n"; \
	fi; \
	printf "  \033[32m(~)\033[0m  requires Docker — runnable inside or outside\n"; \
	printf "  (no marker) — runnable inside or outside; required tools must be installed\n\n"

.PHONY: assistant
assistant: ## Build the optional separate model/chat assistant distribution
	@$(call require-commands,java mvn)
	mvn -B -ntp -Passistant-build -pl ecpds-ai-assistant package

require-commands = \
  for command in $(1); do \
    if ! command -v "$$command" >/dev/null 2>&1; then \
      printf "Error: Required command '%s' was not found. Install it and retry.\n" "$$command" >&2; \
      exit 1; \
    fi; \
  done

# Check if inside or outside the development container
is-dev-container = \
  if [ "$$IN_DEV_CONTAINER" = "$(1)" ]; then \
    printf "$(RED)Error: This target can only be run $(2) the development container$(RESET)\n"; \
    exit 1; \
  fi

# Check that Docker (or Podman) is available
check-docker = \
  if ! command -v $(DOCKER) > /dev/null 2>&1; then \
    printf "$(RED)Error: '$(DOCKER)' is not available. Install Docker (or Podman) to use this target.$(RESET)\n"; \
    exit 1; \
  fi

# Check if the development container exists and is running
get-dev-state = \
  containers=$$($(DOCKER) ps -a --format '{{.Names}} {{.State}}') || exit 1; \
  state=$$(printf '%s\n' "$$containers" | awk '$$1 == "$(CONTAINER_NAME)" { print $$2 }')

check-dev-container = \
  @$(get-dev-state); \
  if [ -z "$$state" ]; then \
    printf "$(RED)Error: The development container '$(CONTAINER_NAME)' does not exist.$(RESET)\n"; \
    exit 1; \
  elif [ "$$state" != "running" ]; then \
    printf "$(RED)Error: The development container '$(CONTAINER_NAME)' is not running.$(RESET)\n"; \
    exit 1; \
  fi

# Check if the development container exists
dev-container-exists = \
  @$(get-dev-state); \
  if [ -n "$$state" ]; then \
      printf "$(RED)Error: The development container '$(CONTAINER_NAME)' already exists.$(RESET)\n"; \
      exit 1; \
  fi

select-dev-container = \
	$(get-dev-state); \
	if [ -n "$$state" ]; then \
		printf "Development container '%s' already exists (%s).\n" "$(CONTAINER_NAME)" "$$state"; \
		printf "  1) Reuse it (start if stopped, then log in)\n"; \
		printf "  2) Replace it and $(1) a fresh image (container-only files will be lost)\n"; \
		printf "  3) Cancel\n"; \
		if ! read -r -p "Choose [1/2/3]: " choice; then \
			printf "Error: No choice received; container left unchanged.\n" >&2; exit 1; \
		fi; \
		case "$$choice" in \
			1) \
				if [ "$$state" != "running" ]; then $(DOCKER) start $(CONTAINER_NAME); fi; \
				$(MAKE) login ARCH=$(ARCH); exit 0 ;; \
			2) ;; \
			3) printf "Cancelled; container left unchanged.\n"; exit 0 ;; \
			*) printf "Error: Invalid choice; container left unchanged.\n" >&2; exit 1 ;; \
		esac; \
	fi

build-dev-image = cd .devcontainer && $(DOCKER) build --platform linux/$(ARCH) -f Dockerfile -t $(IMAGE_NAME) .

# Conditional targets based on the environment
.PHONY: help dev dev-pull .dev-cntnr .run login rm-dev git-publish git-merge \
        get-geodb get-licenses build build-sa build-cli cr-login push push-dev push-sa push-cli push-native push-sa-native push-cli-native manifest sa-manifest cli-manifest release-tools \
        dev-secrets start-db stop-db start-openbao stop-openbao start-hawtio stop-hawtio start-otel stop-otel logs-otel start-fdb stop-fdb logs-fdb start-backend stop-backend \
        docs docs-embed docs-screenshots docs-preview docs-publish \
        clean info

# ─── Development container ────────────────────────────────────────────────────
# ARCH selects the target arch (defaults to native; override e.g. ARCH=arm64 to
# build/run a second, side-by-side dev container for another arch).
dev: ## Build, run and login into the development container (*) [ARCH=amd64|arm64]
	@$(call is-dev-container,true,outside)
	@$(call check-docker)
	@set -e -o pipefail; \
	$(call select-dev-container,build); \
	( $(build-dev-image) ); \
	if [ -n "$$state" ]; then $(DOCKER) rm -f $(CONTAINER_NAME); fi; \
	$(MAKE) .run ARCH=$(ARCH); \
	$(MAKE) login ARCH=$(ARCH)

dev-pull: ## Download, run and login into the development container (*) [ARCH=amd64|arm64]
	@$(call is-dev-container,true,outside)
	@$(call check-docker)
	@set -e -o pipefail; \
	$(call select-dev-container,download); \
	$(DOCKER) pull ghcr.io/ecmwf/open-ecpds/dev:$(ARCH); \
	$(DOCKER) tag ghcr.io/ecmwf/open-ecpds/dev:$(ARCH) $(IMAGE_NAME); \
	if [ -n "$$state" ]; then $(DOCKER) rm -f $(CONTAINER_NAME); fi; \
	$(MAKE) .run ARCH=$(ARCH); \
	$(MAKE) login ARCH=$(ARCH)

.dev-cntnr: ## Build the development container (*) [ARCH=amd64|arm64]
	@$(call is-dev-container,true,outside)
	@$(call dev-container-exists)
	$(build-dev-image)

.run: ## Run the development container (*) [ARCH=amd64|arm64]
	@$(call is-dev-container,true,outside)
	@$(call check-docker)
	@$(call dev-container-exists)
	@mkdir -p "$(HOME)/.aws"
	@[ -f "$(HOME)/.aws/credentials" ] || cp .devcontainer/.aws-credentials "$(HOME)/.aws/credentials"
	@mkdir -p "$(HOME)/.claude"
	@[ -f "$(HOME)/.claude/.claude.json" ] || echo '{"hasCompletedOnboarding": true}' > "$(HOME)/.claude/.claude.json"
	@$(DOCKER) run -d \
		--platform linux/$(ARCH) \
		-v /var/run/docker.sock:/var/run/docker.sock \
		-v "$(HOME)/.kube:/root/.kube" \
		-v "$(HOME)/.copilot:/root/.copilot" \
		-v "$(HOME)/.claude:/root/.claude" \
		-e CLAUDE_CONFIG_DIR=/root/.claude \
		-v "$(HOME)/.ssh:/root/.ssh" \
		-v "$(HOME)/.aws:/root/.aws" \
		-v "$(WORKSPACE):/workspaces" \
		-e "DOCKER_HOST_WORKSPACE=$(DOCKER_HOST_WORKSPACE)" \
		-e "DOCKER_HOST_OS=$(DOCKER_HOST_OS)" \
		--name $(CONTAINER_NAME) \
		--add-host=ecpds-mover:host-gateway \
		-p $(HOST_DOCS_PORT):$(DOCS_PORT) \
		$(IMAGE_NAME) \
		sleep infinity
	@$(DOCKER) exec -w "$(WORKDIR)" $(CONTAINER_NAME) python3 scripts/dev-secrets.py < /dev/null

login: ## Log in to the running development container (*) with GitHub Copilot and Claude Code tokens
	@$(call is-dev-container,true,outside)
	@$(call check-dev-container)
	@ENVS=""; \
	TOKEN="$${GH_TOKEN:-$$GITHUB_TOKEN}"; \
	[ -n "$$TOKEN" ] && ENVS="$$ENVS GH_TOKEN=$$TOKEN"; \
	[ -n "$$CLAUDE_CODE_OAUTH_TOKEN" ] && ENVS="$$ENVS CLAUDE_CODE_OAUTH_TOKEN=$$CLAUDE_CODE_OAUTH_TOKEN"; \
	$(DOCKER) exec -it -w "$(WORKDIR)" $(CONTAINER_NAME) env $$ENVS /bin/bash

rm-dev: ## Stop the development container, then remove both its container and image. (*) [ARCH=amd64|arm64]
	@$(call is-dev-container,true,outside)
	@set -e; $(get-dev-state); \
	if [ -z "$$state" ]; then \
		printf "Error: Development container '%s' does not exist.\n" "$(CONTAINER_NAME)" >&2; exit 1; \
	fi; \
	if [ "$$state" = "running" ]; then $(DOCKER) stop $(CONTAINER_NAME); fi; \
	$(DOCKER) rm $(CONTAINER_NAME)
	@$(DOCKER) rmi $(IMAGE_NAME)
	@if [ -d "$(DOCKER_HOST_WORKSPACE)/$(DB_DATA_DIR)" ]; then \
		echo ""; \
		echo "Note: local service data directories still exist:"; \
		[ -d "$(DOCKER_HOST_WORKSPACE)/$(DB_DATA_DIR)" ] && echo "  $(DB_DATA_DIR)"; \
		read -p "Delete them too? (y/N) " answer; \
		if [ "$$answer" = "y" ] || [ "$$answer" = "Y" ]; then \
			rm -rf "$(DOCKER_HOST_WORKSPACE)/$(DB_DATA_DIR)"; \
			mkdir -p "$(DOCKER_HOST_WORKSPACE)/$(DB_DATA_DIR)"; \
			printf '# Ignore everything in this directory\n*\n# Except this file\n!.gitignore\n' \
				> "$(DOCKER_HOST_WORKSPACE)/$(DB_DATA_DIR)/.gitignore"; \
			echo "Data directories removed."; \
		else \
			echo "Data directories kept. They will be reused if you run 'make dev' again."; \
		fi \
	fi

# ─── GitHub ───────────────────────────────────────────────────────────────────
git-publish: export GIT_PUBLISH_BRANCH = $(BRANCH)
git-publish: export GIT_PUBLISH_MESSAGE = $(MESSAGE)
git-publish: ## Commit all non-ignored changes, push and open a PR [BRANCH=name] [MESSAGE="commit"]
	@$(call require-commands,git gh)
	@bash scripts/git-publish.sh

git-merge: ## Merge current branch's PR when GitHub requirements are met
	@$(call require-commands,git gh)
	@bash scripts/git-merge.sh

# ─── Build ────────────────────────────────────────────────────────────────────
get-geodb: ## Fetch latest GeoLite2-City (MaxMind.com) CDN files
	@$(call require-commands,wget gunzip)
	wget -qO- https://cdn.jsdelivr.net/npm/geolite2-city/GeoLite2-City.mmdb.gz | \
		gunzip -c > etc/master/conf/GeoLite2-City.mmdb

get-licenses: ## Fetch license information for all dependencies (**)
	@$(call is-dev-container,"",inside)
	@mvn license:download-licenses

build: ## Compile java sources into JARs, create RPMs and Docker images (**)
	@$(call is-dev-container,"",inside)
	@echo -n "$(TAG)" > VERSION
	@$(MAKE) docs-embed
	@mvn package $(MCP_MAVEN_PROFILE) -Dmaven.test.skip=true
	@cd docker && $(MAKE) all

build-sa: ## Build the standalone all-in-one Docker image (**)
	@$(call is-dev-container,"",inside)
	@echo -n "$(TAG)" > VERSION
	@$(MAKE) docs-embed
	@mvn package $(MCP_MAVEN_PROFILE) -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.test.skip=true
	@cd docker && $(MAKE) get-rpms && $(MAKE) get-licenses && $(MAKE) build-java && $(MAKE) build-sa ASSISTANT=$(ASSISTANT)

build-cli: ## Build the ecpds CLI Docker image (**)
	@$(call is-dev-container,"",inside)
	@echo -n "$(TAG)" > VERSION
	@mvn package -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.test.skip=true
	@cd docker && $(MAKE) get-rpms && $(MAKE) build-cli

release-tools: ## Copy native ecpds binary to release/ with arch suffix for GitHub Release upload (**)
	@$(call is-dev-container,"",inside)
	$(eval NATIVE_ARCH := $(shell uname -m | sed 's/x86_64/amd64/;s/aarch64/arm64/'))
	@mkdir -p release
	@cp ecpds-native/target/ecpds release/ecpds-$(NATIVE_ARCH)
	@echo "release/ecpds-$(NATIVE_ARCH) ready for upload to GitHub Releases"

cr-login: ## Log in to the CR registry (according to '.settings/.cr-credentials') (~)
	@$(call check-docker)
	@cd docker && $(MAKE) login

push: ## Push locally-built service images to CR as single-arch (no manifest) (~)
	@$(call check-docker)
	@cd docker && $(MAKE) push

push-dev: ## Push the locally-built development image to CR (~) [ARCH=amd64|arm64]
	@$(call check-docker)
	@cd docker && $(MAKE) push-dev ARCH=$(ARCH)

push-sa: ## Push locally-built standalone image to CR as single-arch (no manifest) (~)
	@$(call check-docker)
	@cd docker && $(MAKE) push-sa

push-cli: ## Push locally-built CLI image to CR as single-arch (no manifest) (~)
	@$(call check-docker)
	@cd docker && $(MAKE) push-cli

push-native: ## Build and push native arch image to CR with arch suffix — run on each machine (**)
	@$(call is-dev-container,"",inside)
	@cd docker && $(MAKE) .check-native-release
	@echo -n "$(TAG)" > VERSION
	@$(MAKE) docs-embed
	@mvn package $(MCP_MAVEN_PROFILE) -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.test.skip=true
	@cd docker && $(MAKE) get-rpms && $(MAKE) get-licenses && $(MAKE) build-java && $(MAKE) push-native

push-sa-native: ## Build and push native arch standalone image with arch suffix — run on each machine (**)
	@$(call is-dev-container,"",inside)
	@cd docker && $(MAKE) .check-native-release
	@echo -n "$(TAG)" > VERSION
	@$(MAKE) docs-embed
	@mvn package $(MCP_MAVEN_PROFILE) -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.test.skip=true
	@cd docker && $(MAKE) get-rpms && $(MAKE) get-licenses && $(MAKE) build-java && $(MAKE) push-sa-native

push-cli-native: ## Build and push native arch CLI image with arch suffix — run on each machine (**)
	@$(call is-dev-container,"",inside)
	@cd docker && $(MAKE) .check-native-release
	@echo -n "$(TAG)" > VERSION
	@mvn package -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.test.skip=true
	@cd docker && $(MAKE) get-rpms && $(MAKE) push-cli-native

manifest: ## Combine arch images into a multi-arch manifest on CR (~)
	@cd docker && $(MAKE) manifest

sa-manifest: ## Combine arch standalone images into a multi-arch manifest on CR (~)
	@cd docker && $(MAKE) sa-manifest

cli-manifest: ## Combine arch CLI images into a multi-arch manifest on CR (~)
	@cd docker && $(MAKE) cli-manifest

# ─── Local backend dependencies ──────────────────────────────────────────────
dev-secrets: ## Prepare local credentials or interactively choose regeneration
	@$(call require-commands,python3 keytool)
	@python3 scripts/dev-secrets.py --interactive

start-db: ## Build and start the database service (~)
	@$(call check-docker)
	@if [ -d "$(DB_DATA_DIR)/mysql" ] || [ -d "$(DB_DATA_DIR)/ecpds" ]; then \
		echo "WARNING: A database already exists in '$(DB_DATA_DIR)'."; \
		echo "If you keep it, the SQL initial script will NOT be executed."; \
		read -p "Delete existing database data and reinitialize? (y/N) " answer; \
		if [ "$$answer" = "y" ] || [ "$$answer" = "Y" ]; then \
			$(MAKE) stop-db || exit $$?; \
			echo "Deleting existing database data..."; \
			rm -rf $(DB_DATA_DIR)/*; \
	else \
		echo "Keeping existing database data..."; \
		fi \
	fi
	@cd docker && $(MAKE) build-db
	@cd run/bin/ecpds && $(MAKE) up svc=database

stop-db: ## Stop the database service (~)
	@$(call check-docker)
	@cd run/bin/ecpds && $(MAKE) down svc=database

start-openbao: ## Build and start the local TLS OpenBao service (~)
	@$(call check-docker)
	@$(MAKE) -C docker build-openbao
	@$(MAKE) -C run/bin/ecpds up svc=openbao

stop-openbao: ## Stop local OpenBao without removing vault data (~)
	@$(call check-docker)
	@$(MAKE) -C run/bin/ecpds down svc=openbao

start-otel: ## Start the local OpenTelemetry test Collector (OTLP HTTP on localhost:4318) (~)
	@$(call check-docker)
	@cd run/bin/ecpds && $(MAKE) up svc=otel
	@for attempt in {1..30}; do \
		if [ "$$($(DOCKER) inspect --format '{{.State.Running}}' ecpds-otel)" != "true" ]; then \
			$(DOCKER) logs ecpds-otel; exit 1; \
		fi; \
		if $(DOCKER) logs ecpds-otel 2>&1 | grep -q 'Everything is ready'; then \
			printf "$(GREEN)Test Collector ready:$(RESET) http://127.0.0.1:4318 (use make logs-otel)\n"; \
			exit 0; \
		fi; \
		sleep 1; \
	done; \
	$(DOCKER) logs ecpds-otel; \
	echo "Error: Test Collector did not become ready within 30 seconds." >&2; exit 1

stop-otel: ## Stop and remove the test Collector (its captured logs are discarded) (~)
	@$(call check-docker)
	@cd run/bin/ecpds && $(MAKE) down svc=otel

logs-otel: ## Follow decoded logs, traces and metrics received by the test Collector (~)
	@$(call check-docker)
	@$(DOCKER) logs --follow ecpds-otel

start-fdb: ## Build and start local FDB for IDE testing (catalogue on localhost:19100) (~)
	@$(call check-docker)
	@$(MAKE) -C docker build-fdb DOCKER="$(DOCKER)" ARCH="$(ARCH)" FDB_IMAGE="$(FDB_IMAGE)"
	@FDB_IMAGE="$(FDB_IMAGE)" $(MAKE) -C run/bin/ecpds up svc=fdb
	@for attempt in {1..90}; do \
		state=$$($(DOCKER) inspect --format '{{.State.Status}} {{.State.Health.Status}}' ecpds-fdb) || exit 1; \
		case "$$state" in \
			"running healthy") \
				printf "$(GREEN)FDB ready:$(RESET) 127.0.0.1:19100 (use make logs-fdb)\n"; exit 0 ;; \
			"running starting") sleep 1 ;; \
			*) $(DOCKER) logs ecpds-fdb; echo "Error: FDB did not start: $$state" >&2; exit 1 ;; \
		esac; \
	done; \
	$(DOCKER) logs ecpds-fdb; \
	echo "Error: FDB did not become ready within 90 seconds." >&2; exit 1

stop-fdb: ## Stop local FDB without deleting archived data (~)
	@$(call check-docker)
	@$(DOCKER) stop --time 60 ecpds-fdb

logs-fdb: ## Follow local FDB catalogue and store logs (~)
	@$(call check-docker)
	@$(DOCKER) logs --follow ecpds-fdb

start-hawtio: ## Build and start the Hawtio JMX web console, with its integrated Basic Auth gateway (~)
	@$(call check-docker)
	@cd docker && $(MAKE) build-hawtio
	@# On macOS, target the host when master/monitor/mover are not running as containers
	@# (e.g. launched from an IDE); unused by the Linux compose file (host networking).
	@jhost="$${HAWTIO_JOLOKIA_HOST:-}"; \
	if [ -z "$$jhost" ] && [ -z "$$($(DOCKER) ps -q -f name=^master$$ -f name=^monitor$$ -f name=^mover$$)" ]; then \
		jhost=host.docker.internal; \
	fi; \
	[ -n "$$jhost" ] && echo "Hawtio preset connections target: $$jhost"; \
	cd run/bin/ecpds && HAWTIO_JOLOKIA_HOST="$$jhost" $(MAKE) up svc=hawtio
	@printf "\n$(GREEN)Hawtio:$(RESET) http://localhost:8080/hawtio\n"
	@echo "Credentials: run/etc/ecpds/development-secrets/compose.env (private local file)."
	@printf "$(GREEN)Connect/Remote page pre-filled:$(RESET) http://localhost:8080/hawtio/connect/remote\n"

stop-hawtio: ## Stop the Hawtio JMX web console and its integrated gateway (~)
	@$(call check-docker)
	@cd run/bin/ecpds && $(MAKE) down svc=hawtio

start-backend: ## Start database, OpenTelemetry, OpenBao, Hawtio and FDB (~)
	@$(MAKE) start-db
	@$(MAKE) start-otel
	@$(MAKE) start-openbao
	@$(MAKE) start-hawtio
	@$(MAKE) start-fdb

stop-backend: ## Stop all backend dependencies, preserving persistent data (~)
	@$(call check-docker)
	@$(MAKE) -C run/bin/ecpds stop svc="fdb hawtio openbao otel database"

# ─── Documentation ────────────────────────────────────────────────────────────
docs: ## Build the documentation site (MkDocs + JavaDocs) into site/ (**)
	@$(call is-dev-container,"",inside)
	@echo "Generating JavaDocs..."
	@mvn javadoc:javadoc -pl ecpds-core -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.javadoc.failOnError=false -q
	@echo "Building MkDocs static site..."
	@mkdocs build --strict
	@echo "Copying JavaDocs into $(SITE_DIR)/javadoc/ ..."
	@mkdir -p $(SITE_DIR)/javadoc
	@cp -r $(JAVADOC_SRC)/. $(SITE_DIR)/javadoc/
	@echo "Site ready at: $(CURDIR)/$(SITE_DIR)/"

docs-embed: ## Build the documentation site (MkDocs + JavaDocs) directly into the Monitor htdocs/, so releases ship the docs matching their own version (**)
	@$(call is-dev-container,"",inside)
	@echo "Generating JavaDocs..."
	@mvn javadoc:javadoc -pl ecpds-core -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.javadoc.failOnError=false -q
	@echo "Building MkDocs static site into $(MONITOR_DOCS_DIR)/ ..."
	@rm -rf $(MONITOR_DOCS_DIR)
	@mkdocs build --strict --site-dir $(MONITOR_DOCS_DIR)
	@echo "Copying JavaDocs into $(MONITOR_DOCS_DIR)/javadoc/ ..."
	@mkdir -p $(MONITOR_DOCS_DIR)/javadoc
	@cp -r $(JAVADOC_SRC)/. $(MONITOR_DOCS_DIR)/javadoc/
	@echo "Embedded documentation ready at: $(CURDIR)/$(MONITOR_DOCS_DIR)/"

docs-screenshots: ## Regenerate Monitor UI screenshots from a running standalone container (**)
	@$(call is-dev-container,"",inside)
	@echo "Use a disposable instance with synthetic data; screenshots may contain sensitive information."
	@MONITOR_UI_BASE="$${MONITOR_UI_BASE:-https://$(MONITOR_UI_HOST):$(MONITOR_UI_PORT)}" \
	 python3 scripts/crawl_monitor_ui.py $(SCREENSHOT_FLAGS)

docs-preview: ## Serve the documentation locally for testing, accessible from the Docker host (**)
	@$(call is-dev-container,"",inside)
	@echo "Generating JavaDocs..."
	@mvn javadoc:javadoc -pl ecpds-core -Dcheckstyle.skip=true -Dspotbugs.skip=true -Dmaven.javadoc.failOnError=false -q
	@echo "Copying JavaDocs into docs/javadoc/ for local preview..."
	@mkdir -p docs/javadoc
	@cp -r $(JAVADOC_SRC)/. docs/javadoc/
	@trap 'echo "Cleaning up docs/javadoc/..."; rm -rf docs/javadoc' EXIT INT TERM; \
	 echo "Starting MkDocs on http://$(DOCS_HOST):$(DOCS_PORT) ..."; \
	 mkdocs serve --dev-addr $(DOCS_HOST):$(DOCS_PORT)

docs-publish: docs ## Build and publish the documentation to GitHub Pages (**)
	@$(call is-dev-container,"",inside)
	@echo "Deploying to GitHub Pages (gh-pages branch)..."
	@ghp-import -n -p -f $(SITE_DIR)
	@echo "Published at https://ecmwf.github.io/open-ecpds/"
	@rm -rf $(SITE_DIR)

# ─── Utilities ────────────────────────────────────────────────────────────────
clean: ## Stop containers; delete runtime/vault/FDB data, images, JARs, RPMs and dependencies (**)
	@$(call is-dev-container,"",inside)
	@cd run/bin/ecpds && $(MAKE) -s clean
	@cd docker && $(MAKE) -s rm-images ARCH=$(ARCH) || exit 1
	@cd docker && $(MAKE) clean  || exit 1
	@mvn clean  || exit 1
	@rm -f lib/*.jar lib/*.pom || exit 1
	@rm -rf $(SITE_DIR)
	@rm -rf $(MONITOR_DOCS_DIR)

info: ## Output the configuration (~)
	@$(call check-docker)
	@printf "\n"
	@if [ -n "$(IN_DEV_CONTAINER)" ]; then \
		printf "$(GREEN)╔══════════════════════════════════════════╗\n"; \
		printf "║   ✔  Inside the development container    ║\n"; \
		printf "╚══════════════════════════════════════════╝$(RESET)\n"; \
	else \
		printf "$(RED)╔══════════════════════════════════════════╗\n"; \
		printf "║   ✘  Outside the development container   ║\n"; \
		printf "╚══════════════════════════════════════════╝$(RESET)\n"; \
	fi
	@printf "\n"
	@printf "$(GREEN)── Project ──────────────────────────────────$(RESET)\n"
	@printf "  %-24s %s\n" "Name:"       "$(PROJECT_NAME)"
	@printf "  %-24s %s\n" "Version:"    "$(TAG)"
	@printf "  %-24s %s\n" "Workspace:"  "$(DOCKER_HOST_WORKSPACE)"
	@printf "\n"
	@printf "$(GREEN)── Development container ────────────────────$(RESET)\n"
	@printf "  %-24s %s\n" "Arch:"       "$(ARCH)"
	@printf "  %-24s %s\n" "Image:"      "$(IMAGE_NAME)"
	@printf "  %-24s %s\n" "Container:"  "$(CONTAINER_NAME)"
	@$(get-dev-state); \
	if [ "$$state" = "running" ]; then \
		printf "  %-24s $(GREEN)%s$(RESET)\n" "Status:" "running"; \
	elif [ -n "$$state" ]; then \
		printf "  %-24s $(RED)%s$(RESET)\n" "Status:" "stopped"; \
	else \
		printf "  %-24s %s\n" "Status:" "not created"; \
	fi
	@printf "  %-24s %s\n" "Docs port:"  "$(HOST_DOCS_PORT) -> $(DOCS_PORT) (container)"
	@printf "\n"
	@printf "$(GREEN)── Docker / container engine ────────────────$(RESET)\n"
	@printf "  %-24s %s\n" "Command:"    "$(DOCKER)"
	@printf "  %-24s %s\n" "Version:"    "$$($(DOCKER) --version)"
	@printf "  %-24s %s\n" "Host OS:"    "$(DOCKER_HOST_OS)"
	@printf "  %-24s %s\n" "Guest OS:"   "$(DOCKER_GUEST_OS)"
	@if [ -n "$(BUILD_OPTS)" ]; then \
		printf "  %-24s %s\n" "Build options:" "$(BUILD_OPTS)"; \
	fi
	@printf "\n"
	@printf "$(GREEN)── Local services ───────────────────────────$(RESET)\n"
	@printf "  %-24s %s\n" "DB data dir:" \
		"$(if $(wildcard $(DB_DATA_DIR)/ecpds),$(DB_DATA_DIR) (exists),$(DB_DATA_DIR) (not initialised))"
	@printf "\n"
	@printf "$(GREEN)── Toolchain (inside container only) ────────$(RESET)\n"
	@if [ -n "$(IN_DEV_CONTAINER)" ]; then \
		printf "  %-24s %s\n" "Java:" "$$(java -version 2>&1 | head -1)"; \
		printf "  %-24s %s\n" "Maven:" "$$(mvn -version 2>/dev/null | head -1)"; \
		printf "  %-24s %s\n" "MkDocs:" "$$(mkdocs --version 2>/dev/null)"; \
		printf "  %-24s %s\n" "Python:" "$$(python3 --version 2>/dev/null)"; \
	else \
		printf "  (run from inside the dev container to see toolchain versions)\n"; \
	fi
	@printf "\n"
	@printf "$(GREEN)── Monitor UI screenshots ───────────────────$(RESET)\n"
	@printf "  %-24s %s\n" "Default URL:" "https://$(MONITOR_UI_HOST):$(MONITOR_UI_PORT)"
	@printf "\n"
