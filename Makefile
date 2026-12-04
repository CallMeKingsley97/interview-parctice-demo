.PHONY: db-up db-down backend-run backend-test backend-package

db-up:
	docker compose up -d postgres

db-down:
	docker compose down

backend-run:
	cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local

backend-test:
	cd backend && ./mvnw test

backend-package:
	cd backend && ./mvnw -DskipTests package
