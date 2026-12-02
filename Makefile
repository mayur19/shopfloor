# Builds with the JDK alone (javac --release 21). Maven users: see pom.xml.
JAVAC   ?= javac
JAVA    ?= java
PROFILE ?= tiny
HEAP    ?= 8g
DATA    ?= data/$(PROFILE)

MAIN_SRC := $(shell find src/main/java -name '*.java')
TEST_SRC := $(shell find src/test/java -name '*.java')
CP       := build/classes
RUN      := $(JAVA) -Xmx$(HEAP) -cp $(CP) shopfloor.cli.Main

.PHONY: all build test gen verify-history fixtures bars bench serve web clean

all: build

build: build/.main

build/.main: $(MAIN_SRC)
	@mkdir -p build/classes
	$(JAVAC) --release 21 -Xlint:all -Werror -d build/classes $(MAIN_SRC)
	@touch $@

build/.test: build/.main $(TEST_SRC)
	@mkdir -p build/test-classes
	$(JAVAC) --release 21 -Xlint:all -Werror -cp build/classes -d build/test-classes $(TEST_SRC)
	@touch $@

test: build/.test
	$(JAVA) -cp build/classes:build/test-classes shopfloor.testing.TestRunner build/test-classes $(ONLY)

gen: build
	$(RUN) gen --profile $(PROFILE) --out $(DATA)

verify-history: build
	$(RUN) verify-history --data $(DATA)

fixtures: build
	$(RUN) fixtures

bars: build
	$(RUN) bars --data $(DATA)

bench: build
	$(RUN) bench --data $(DATA)

web:
	cd web && npm run build

serve: build web
	$(RUN) serve --data $(DATA)

clean:
	rm -rf build
