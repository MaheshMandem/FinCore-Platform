# FinCore — Enterprise Banking & FinTech Flagship Platform (All 6 Sprints Complete)

A cohesive, production-oriented 4-microservice FinTech & Core Banking platform integrating **Java 17, Spring Boot, Oracle SQL, Apache Kafka, Redis, Python FastAPI + scikit-learn, Prometheus, Grafana, Docker, JUnit, and pytest**.

## One Common Command (Start / Stop / Status / Test)

```powershell
.\fincore.ps1 start     # Package & start all 4 services (:8080, :8081, :8082, :8083)
.\fincore.ps1 stop      # Stop all 4 services cleanly
.\fincore.ps1 restart   # Clean stop + rebuild + start
.\fincore.ps1 status    # Check running status, PIDs, and Swagger URLs
.\fincore.ps1 logs      # View recent logs from all 4 services
.\fincore.ps1 test      # Run Java 17 (mvn test) + Python (pytest) test suites
```

After running `.\fincore.ps1 start`, run the 3-minute end-to-end interview demo:
```powershell
.\demo.ps1
```

### Service Endpoints
- **Secured API Gateway (`:8082`):** http://localhost:8082/swagger-ui.html
- **Core Banking & Ledger (`:8080`):** http://localhost:8080/swagger-ui.html
- **Payment Orchestrator (`:8081`):** http://localhost:8081/swagger-ui.html
- **Python Risk, Fraud & Recon (`:8083`):** http://localhost:8083/docs

### Docker Mode (Oracle Free 23ai, Redis, Kafka, Prometheus, Grafana)
```powershell
.\fincore.ps1 start -Docker
.\fincore.ps1 stop -Docker
```

## Study Material & Interview Preparation
- Sprint 1 (Double-Entry Ledger, Locking, Idempotency): [docs/LEARNING_GUIDE.md](docs/LEARNING_GUIDE.md)
- Sprint 2 (Escrow Sagas, Kafka Outbox, Circuit Breaker, DLQ): [docs/LEARNING_GUIDE_SPRINT2.md](docs/LEARNING_GUIDE_SPRINT2.md)
- Sprint 3 (JWT/RBAC Gateway, Redis Rate Limiting, KYC, Loans, Audit): [docs/LEARNING_GUIDE_SPRINT3.md](docs/LEARNING_GUIDE_SPRINT3.md)
- Sprint 4 (Hybrid Fraud ML, Human Review, T+1 Recon): [docs/LEARNING_GUIDE_SPRINT4.md](docs/LEARNING_GUIDE_SPRINT4.md)
- Sprint 5 (Prometheus, Grafana, p99 Load Testing, CI/CD): [docs/LEARNING_GUIDE_SPRINT5.md](docs/LEARNING_GUIDE_SPRINT5.md)
- Sprint 6 (ADRs & Interview Cheatsheet): [docs/INTERVIEW_CHEATSHEET.md](docs/INTERVIEW_CHEATSHEET.md) & [docs/adr/](docs/adr/)
