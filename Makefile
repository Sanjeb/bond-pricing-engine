IMAGE ?= bond-pricing-engine

.PHONY: run test bench serve build

build:
	docker build -t $(IMAGE) .

run: build
	docker run --rm $(IMAGE)

serve: build
	docker run --rm -p 8080:8080 $(IMAGE) java -jar /app/app.jar serve

test:
	./mvnw -q -B test

bench:
	./mvnw -q -B test-compile exec:exec -Dexec.classpathScope=test -Dexec.executable=java \
		-Dexec.args="-cp %classpath org.openjdk.jmh.Main dev.bondengine.bench -f 1 -wi 2 -i 3 -w 1s -r 2s"
