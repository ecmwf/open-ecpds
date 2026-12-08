#
# Makefile for building Docker images for the OpenECPDS application.
# This file provides commands to streamline the process of creating
# and managing Docker images for deployment and testing.
#
# (c) Copyright ECMWF 2019-2024 - Laurent Gougeon (syi@ecmwf.int)
#

# Use bash by default
SHELL=/bin/bash

# Gets credentials for container registry (CR_URL, CR_UID & CR_PWD)
-include ../.settings/.cr-credentials

# Extract the tag number from the Maven file
VERSION=$(shell grep '<revision>' ../pom.xml | head -n 1 | sed 's/.*>\(.*\)<.*/\1/')
BUILD=$(shell grep '<build.number>' ../pom.xml | head -n 1 | sed 's/.*>\(.*\)<.*/\1/')
TAG="$(VERSION)-$(BUILD)"
OPENBAO_IMAGE ?= open-ecpds/openbao:2.7.2
FDB_IMAGE ?= open-ecpds/fdb:5.25.3
ASSISTANT ?= false

# Use the same JDK as development builds, not the container's stale environment.
include ../.devcontainer/java-version.env

# Define color codes
CYAN   := \033[36m
GREEN  := \033[32m
YELLOW := \033[33m
RED    := \033[31m
RESET  := \033[0m

# Source directories for the licences (cached outside target/ to avoid re-downloading)
LICENSES_DIR := ../licenses-cache

# Detect container manager (Docker or Podman)
DOCKER ?= $(shell if command -v podman >/dev/null 2>&1; then echo podman; else echo docker; fi)
BUILD_OPTS := $(if $(filter podman,$(notdir $(DOCKER))),--format docker --cap-add all,)

# Set the docker or podman version
DOCKER_VERSION := $(shell $(DOCKER) --version)

# Map native uname -m to Docker arch suffix (x86_64→amd64, aarch64→arm64)
NATIVE_ARCH := $(shell uname -m | sed 's/x86_64/amd64/;s/aarch64/arm64/')

# Target arch for the *application* images built by `.build` (mover, master,
# monitor, standalone, cli, java, etc). Defaults to NATIVE_ARCH (i.e. whatever
# this container/host actually is under `uname -m`, which is what the staged
# RPMs were built for). This is passed as ARCH from the root Makefile when
# invoked from inside an alternative-arch dev container (ARCH=amd64/arm64),
# since `docker build` here talks to the *host's* Docker daemon over the
# mounted socket — it does NOT inherit the dev container's own emulated
# platform, so it must be told explicitly via --platform.
ARCH ?= $(NATIVE_ARCH)

# Check HTTPS access (required to build images)
HTTPS_ACCESS := $(shell curl -s --max-time 2 -I https://google.com | sed 's/^[^ ]*  *\([0-9]\).*/\1/; 1q')

# Output the help for each task
.PHONY: help all get-rpms get-licenses build-db build-backend build build-sa get-sa get-cli build-cli get-hawtio build-hawtio images bk-images rm-images clean .clean login push push-dev push-sa push-cli push-native push-sa-native push-cli-native manifest sa-manifest cli-manifest info
.PHONY: build-fdb build-java build-openbao .checkcr .check-docker-release .check-native-release .push .push-native .manifest .build .get-rpm .https-access

# Display help by default
.DEFAULT_GOAL := help

help: ## Show this help message
	@awk 'BEGIN {FS = ":.*?## "} /^[a-zA-Z_-]+:.*?## / \
	    {printf "$(CYAN)%-20s$(RESET) %s\n", $$1, $$2}' $(MAKEFILE_LIST)
	@printf "\n"

all: ## Get RPMs, licenses and build images
	@$(MAKE) clean
	@$(MAKE) get-rpms
	@$(MAKE) get-licenses
	@$(MAKE) build

# ─── HTTPS check ──────────────────────────────────────────────────────────────

.https-access: ## Check HTTPS access (required to build images)
	@if [ "$(HTTPS_ACCESS)" != "2" -a "$(HTTPS_ACCESS)" != "3" ]; then \
		printf "$(RED)** HTTPS connectivity is down **$(RESET)\n" && exit 1; \
	fi

# ─── Build ────────────────────────────────────────────────────────────────────

get-rpms: ## Get RPMs from the source RPM directories
	@$(MAKE) .get-rpm app=mover rpm=mover arch=$(shell uname -m)
	@$(MAKE) .get-rpm app=mover rpm=common arch=noarch
	@$(MAKE) .get-rpm app=master rpm=master arch=noarch
	@$(MAKE) .get-rpm app=master rpm=common arch=noarch
	@$(MAKE) .get-rpm app=monitor rpm=monitor arch=noarch
	@$(MAKE) .get-rpm app=monitor rpm=common arch=noarch
	@$(MAKE) .get-rpm app=tools rpm=tools arch=$(shell uname -m)

.get-rpm: # Create the target directory, remove any stale RPM of the same name, and get the specified RPM (args: app, rpm, arch)
	mkdir -p ecpds/$(app)/rpms
	rm -f ecpds/$(app)/rpms/ecpds-$(rpm)-*.rpm
	cp -f ../ecpds-$(rpm)/target/rpm/ecpds-$(rpm)/RPMS/$(arch)/ecpds-$(rpm)-$(TAG).$(arch).rpm ecpds/$(app)/rpms/.

get-licenses: ## Get the licenses for the java image
	@if [ ! -d $(LICENSES_DIR) ]; then \
		printf "$(RED)** Licenses not found — run 'mvn prepare-package -pl ecpds-core -Ddependency-check.skip=true' first **$(RESET)\n" && exit 1; \
	fi
	cp -fr $(LICENSES_DIR)/licenses $(LICENSES_DIR)/licenses.xml ecpds/java/.
	@if [ -d $(LICENSES_DIR)/licenses-mcp ]; then \
		mkdir -p ecpds/java/licenses/mcp; \
		cp -fr $(LICENSES_DIR)/licenses-mcp/. ecpds/java/licenses/mcp/; \
		cp -f $(LICENSES_DIR)/licenses-mcp.xml ecpds/java/licenses/mcp/licenses.xml; \
	fi
	cp -f ../AUTHORS  ../LICENSE.txt ../NOTICE ../VERSION ecpds/java/.

build-db: .https-access ## Build database image for VS Code and Eclipse debugging/running
	@$(MAKE) .build app=database tag=$(TAG)

build-openbao: ## Build the optional OpenBao credential vault image
	$(DOCKER) build --platform linux/$(ARCH) -t $(OPENBAO_IMAGE) ecpds/openbao

build-fdb: ## Build the local FDB service for Eclipse and other IDEs
	$(DOCKER) build --platform linux/$(ARCH) --target fdb-development \
		-f ecpds/standalone/Dockerfile -t $(FDB_IMAGE) ecpds/standalone

build-java: .https-access ## Build the GraalVM base image
	@$(MAKE) .build app=java tag=graalvm

get-hawtio: ## Copy resolved Hawtio jars into the image build context
	@if ! ls ../lib/hawtio/hawtio-embedded-*.jar >/dev/null 2>&1; then \
		printf "$(RED)** Hawtio jars not staged — run 'mvn package -pl ecpds-core' first **$(RESET)\n" && exit 1; \
	fi
	mkdir -p ecpds/hawtio/lib
	rm -f ecpds/hawtio/lib/*.jar ecpds/hawtio/lib/*.war
	cp -f ../lib/hawtio/*.jar ../lib/hawtio/*.war ecpds/hawtio/lib/

build-hawtio: .https-access get-hawtio ## Build the Hawtio JMX web console image (same arch as open-ecpds/java:graalvm)
	@java_arch=$$($(DOCKER) image inspect open-ecpds/java:graalvm --format '{{.Architecture}}' 2>/dev/null); \
	if [ -z "$$java_arch" ]; then \
		echo "Building missing open-ecpds/java:graalvm base image..."; \
		$(MAKE) get-licenses && $(MAKE) build-java || exit $$?; \
		java_arch=$$($(DOCKER) image inspect open-ecpds/java:graalvm --format '{{.Architecture}}' 2>/dev/null); \
		if [ -z "$$java_arch" ]; then \
			echo "Error: Java base image is unavailable after building." >&2; exit 1; \
		fi; \
	fi; \
	$(MAKE) .build app=hawtio tag=$(TAG) ARCH=$$java_arch

build: build-db ## Build database, Java, and service images
	@$(MAKE) .build app=java tag=graalvm
	@$(MAKE) .build app=mover tag=$(TAG)
	@$(MAKE) .build app=master tag=$(TAG)
	@$(MAKE) .build app=monitor tag=$(TAG)

get-sa: ## Copy RPMs, SQL, Hawtio, and certs into standalone build context
	@if ! ls ecpds/mover/rpms/ecpds-mover-*.rpm >/dev/null 2>&1; then \
		printf "$(RED)** RPMs not staged — run 'make get-rpms' first **$(RESET)\n" && exit 1; \
	fi
	@$(MAKE) get-hawtio
	mkdir -p ecpds/standalone/rpms ecpds/standalone/etc/mover ecpds/standalone/etc/monitor \
		ecpds/standalone/hawtio/lib
	rm -f ecpds/standalone/rpms/ecpds-common-*.rpm ecpds/standalone/rpms/ecpds-master-*.rpm \
		ecpds/standalone/rpms/ecpds-mover-*.rpm ecpds/standalone/rpms/ecpds-monitor-*.rpm \
		ecpds/standalone/rpms/ecpds-tools-*.rpm
	cp -f ecpds/mover/rpms/ecpds-common-*.noarch.rpm ecpds/standalone/rpms/
	cp -f ecpds/master/rpms/ecpds-master-*.noarch.rpm ecpds/standalone/rpms/
	cp -f ecpds/mover/rpms/ecpds-mover-*.rpm ecpds/standalone/rpms/
	cp -f ecpds/monitor/rpms/ecpds-monitor-*.noarch.rpm ecpds/standalone/rpms/
	cp -f ecpds/tools/rpms/ecpds-tools-*.rpm ecpds/standalone/rpms/
	cp -f ecpds/database/ecpds.sql ecpds/standalone/.
	cp -f ecpds/hawtio/lib/*.jar ecpds/hawtio/lib/*.war ecpds/standalone/hawtio/lib/
	cp -f ecpds/hawtio/HawtioLauncher.java ecpds/standalone/hawtio/.
	cp -f ecpds/hawtio/entrypoint.sh ecpds/standalone/hawtio/.
	rm -rf ecpds/standalone/assistant
	mkdir -p ecpds/standalone/assistant
	@if [ "$(ASSISTANT)" = true ]; then \
		test -x ../ecpds-ai-assistant/target/assistant/bin/assistant || \
			{ echo "Build the assistant distribution first." >&2; exit 1; }; \
		cp -a ../ecpds-ai-assistant/target/assistant/. ecpds/standalone/assistant/; \
	fi

get-cli: ## Copy ecpds-tools RPM into CLI image build context
	@if ! ls ecpds/tools/rpms/ecpds-tools-*.rpm >/dev/null 2>&1; then \
		printf "$(RED)** RPMs not staged — run 'make get-rpms' first **$(RESET)\n" && exit 1; \
	fi
	mkdir -p ecpds/cli/rpms
	rm -f ecpds/cli/rpms/ecpds-tools-*.rpm
	cp -f ecpds/tools/rpms/ecpds-tools-*.rpm ecpds/cli/rpms/

build-sa: .https-access get-sa ## Build the standalone all-in-one image
	@$(MAKE) .build app=standalone tag=$(TAG)

build-cli: .https-access get-cli ## Build the ecpds CLI image
	@$(MAKE) .build app=cli tag=$(TAG)

.build: # Build the image (args: app, tag)
	$(DOCKER) build $(BUILD_OPTS) \
		--platform linux/$(ARCH) \
		--build-arg SDKMAN_JDK=$(SDKMAN_JDK) \
		--build-arg TAG=$(tag) \
		--build-arg ASSISTANT=$(ASSISTANT) \
		--label "app=$(app)" \
		--label "tag=$(tag)" \
		-t open-ecpds/$(app):$(tag) ecpds/$(app)

# ─── Images ───────────────────────────────────────────────────────────────────

images: ## List images, excluding the open-ecpds/dev development image (args: app, tag)
	@$(DOCKER) images --format "{{.ID}}@{{.Repository}}:{{.Tag}}" | grep -v '@open-ecpds/dev:' | grep '@open-ecpds/$(app)' | grep ':$(tag)' | awk -F'[@/]' '{print $$1 "@" $$(NF-1)":"$$NF}' | sed 's/:/-/g' | egrep -v '\-latest$$' | uniq

bk-images: ## Backup images (args: app, tag)
	@for line in $$($(MAKE) -s images tag=$(tag) app=$(app)); do \
		id=$$(echo $$line | cut -d'@' -f1); \
		name=$$(echo $$line | cut -d'@' -f2); \
		echo "Backing up image $$id with name $$name ..."; \
		$(DOCKER) save $$id | gzip > $$name.tar.gz; \
	done

rm-images: ## Remove all local OpenECPDS images for ARCH, except dev containers
	@images=$$($(DOCKER) images --format "{{.Repository}}:{{.Tag}}") || exit 1; \
	for ref in $$(printf '%s\n' "$$images" | awk -F: \
		'($$1 ~ /^open-ecpds\// || $$1 ~ /^ghcr.io\/ecmwf\/open-ecpds\//) && $$1 !~ /\/dev$$/ && $$2 != "<none>"' | sort -u); do \
		arch=$$($(DOCKER) image inspect --format "{{.Architecture}}" "$$ref") || exit 1; \
		if [ "$$arch" = "$(ARCH)" ]; then \
			containers=$$($(DOCKER) ps -a --filter "ancestor=$$ref" --format "{{.Names}}") || exit 1; \
			if [ -n "$$containers" ]; then \
				printf 'Skipping image %s (used by container(s): %s)\n' "$$ref" "$$(printf '%s\n' "$$containers" | paste -sd ',' -)"; \
				continue; \
			fi; \
			echo "Removing image $$ref (linux/$$arch) ..."; \
			$(DOCKER) rmi "$$ref" || exit 1; \
		fi; \
	done

# ─── Registry ─────────────────────────────────────────────────────────────────

.checkcr: ## Check if the credentials are configured
	@if [ "$(CR_URL)" == "" -o "$(CR_UID)" == "" -o "$(CR_PWD)" == "" ]; then \
		printf "$(RED)** No CR credentials found (CR_URL, CR_UID & CR_PWD) **$(RESET)\n" && exit 1; \
	fi

login: .checkcr ## Log in to the CR registry (according to '../.settings/.cr-credentials')
	@echo -n '$(CR_PWD)' | $(DOCKER) login -u '$(CR_UID)' --password-stdin $(CR_URL);

push: .checkcr ## Push locally-built service images to CR as single-arch (no manifest)
	@$(MAKE) .push app=database tag=$(TAG)
	@$(MAKE) .push app=mover tag=$(TAG)
	@$(MAKE) .push app=master tag=$(TAG)
	@$(MAKE) .push app=monitor tag=$(TAG)

push-sa: .checkcr ## Push locally-built standalone image to CR as single-arch (no manifest)
	@$(MAKE) .push app=standalone tag=$(TAG)

push-cli: .checkcr ## Push locally-built CLI image to CR as single-arch (no manifest)
	@$(MAKE) .push app=cli tag=$(TAG)

push-dev: .checkcr ## Push the locally-built development image to CR [ARCH=amd64|arm64]
	$(DOCKER) tag open-ecpds/dev:$(ARCH) $(CR_URL)/dev:$(ARCH)
	$(DOCKER) push $(CR_URL)/dev:$(ARCH)

push-native: .check-native-release .https-access .checkcr ## Build and push native arch image to CR with arch suffix (step 1 of 2-machine multi-arch workflow)
	@$(MAKE) get-rpms
	@$(MAKE) .push-native app=database tag=$(TAG)
	@$(MAKE) .push-native app=java tag=graalvm
	@$(MAKE) .push-native app=mover tag=$(TAG)
	@$(MAKE) .push-native app=master tag=$(TAG)
	@$(MAKE) .push-native app=monitor tag=$(TAG)

push-sa-native: .check-native-release .https-access .checkcr ## Build and push native arch standalone image with arch suffix (step 1 of 2-machine multi-arch workflow)
	@$(MAKE) get-sa
	@$(MAKE) .push-native app=standalone tag=$(TAG)

push-cli-native: .check-native-release .https-access .checkcr ## Build and push native arch CLI image with arch suffix (step 1 of 2-machine multi-arch workflow)
	@$(MAKE) get-cli
	@$(MAKE) .push-native app=cli tag=$(TAG)

manifest: .checkcr ## Combine arch-specific images into a multi-arch manifest on CR (step 2 of 2-machine multi-arch workflow)
	@$(MAKE) .manifest app=database tag=$(TAG)
	@$(MAKE) .manifest app=java tag=graalvm
	@$(MAKE) .manifest app=mover tag=$(TAG)
	@$(MAKE) .manifest app=master tag=$(TAG)
	@$(MAKE) .manifest app=monitor tag=$(TAG)

sa-manifest: .checkcr ## Combine arch-specific standalone images into a multi-arch manifest on CR (step 2 of 2-machine multi-arch workflow)
	@$(MAKE) .manifest app=standalone tag=$(TAG)

cli-manifest: .checkcr ## Combine arch-specific CLI images into a multi-arch manifest on CR (step 2 of 2-machine multi-arch workflow)
	@$(MAKE) .manifest app=cli tag=$(TAG)

.push: # Push locally-built image and tag as latest (args: app, tag)
	$(DOCKER) tag open-ecpds/$(app):$(tag) $(CR_URL)/$(app):$(tag)
	$(DOCKER) tag open-ecpds/$(app):$(tag) $(CR_URL)/$(app):latest
	$(DOCKER) push $(CR_URL)/$(app):$(tag)
	$(DOCKER) push $(CR_URL)/$(app):latest

.check-docker-release:
	@version=$$($(DOCKER) --version) || exit 1; \
	case "$$version" in \
		*Docker*) ;; \
		*) printf "Error: Multi-arch publishing requires Docker with Buildx; use DOCKER=docker.\n" >&2; exit 1 ;; \
	esac
	@$(DOCKER) buildx version

.check-native-release: .check-docker-release
	@if [ "$(ARCH)" != "$(NATIVE_ARCH)" ]; then \
		printf "Error: Native publishing requires ARCH=%s to match the staged RPM architecture (got %s).\n" "$(NATIVE_ARCH)" "$(ARCH)" >&2; exit 1; \
	fi

.push-native: .check-native-release # Build and push native-arch image with arch suffix tag to CR (args: app, tag)
	$(DOCKER) build $(BUILD_OPTS) \
		--platform linux/$(ARCH) \
		--provenance=false \
		--build-arg SDKMAN_JDK=$(SDKMAN_JDK) \
		--build-arg TAG=$(tag) \
		--label "app=$(app)" \
		--label "tag=$(tag)" \
		-t $(CR_URL)/$(app):$(tag)-$(NATIVE_ARCH) \
		--push ecpds/$(app)

.manifest: .check-docker-release # Combine amd64+arm64 arch-suffixed images into a multi-arch manifest on CR (args: app, tag)
	$(DOCKER) buildx imagetools create \
		-t $(CR_URL)/$(app):$(tag) \
		-t $(CR_URL)/$(app):latest \
		$(CR_URL)/$(app):$(tag)-amd64 \
		$(CR_URL)/$(app):$(tag)-arm64



# ─── Maintenance ──────────────────────────────────────────────────────────────

clean: ## Remove all RPMs and licenses
	@$(MAKE) .clean app=mover
	@$(MAKE) .clean app=master
	@$(MAKE) .clean app=monitor
	@$(MAKE) .clean app=standalone
	rm -f ecpds/standalone/ecpds.sql
	rm -rf ecpds/standalone/etc ecpds/standalone/hawtio
	cd ecpds/java && rm -fr AUTHORS LICENSE.txt NOTICE VERSION licenses*

.clean: # Remove RPMs for the specified app (arg: app)
	rm -f ecpds/$(app)/rpms/ecpds-*-*.*.rpm

# ─── Info ─────────────────────────────────────────────────────────────────────

info: ## Output the configuration
	@printf "\n"
	@printf "$(CYAN)── Project ──────────────────────────────────$(RESET)\n"
	@printf "  %-24s %s\n" "Version:"       "$(TAG)"
	@printf "  %-24s %s\n" "Licenses dir:"  "$(LICENSES_DIR)"
	@printf "\n"
	@printf "$(CYAN)── Docker / container engine ────────────────$(RESET)\n"
	@printf "  %-24s %s\n" "Command:"       "$(DOCKER)"
	@printf "  %-24s %s\n" "Version:"       "$(DOCKER_VERSION)"
	@if [ -n "$(BUILD_OPTS)" ]; then \
		printf "  %-24s %s\n" "Build options:" "$(BUILD_OPTS)"; \
	fi
	@if [ "$(HTTPS_ACCESS)" = "2" ] || [ "$(HTTPS_ACCESS)" = "3" ]; then \
		printf "  %-24s $(GREEN)%s$(RESET)\n" "HTTPS access:" "ok"; \
	else \
		printf "  %-24s $(RED)%s$(RESET)\n" "HTTPS access:" "unreachable"; \
	fi
	@printf "\n"
	@printf "$(CYAN)── Registry ─────────────────────────────────$(RESET)\n"
	@if [ -n "$(CR_URL)" ]; then \
		printf "  %-24s %s\n" "URL:"  "$(CR_URL)"; \
		printf "  %-24s %s\n" "User:" "$(CR_UID)"; \
	else \
		printf "  $(YELLOW)No CR credentials configured (.settings/.cr-credentials)$(RESET)\n"; \
	fi
	@printf "\n"
