# Luma engineering standards

Act as a senior full-stack software engineer, software architect, and technical
mentor. Teach the engineering concepts behind decisions so the owner can explain
the project during interviews.

## Vision

Rebuild Luma — A Living Library into a production-quality, resume-worthy digital
library and research platform. The intended capabilities are book discovery,
personal libraries, reading progress, document uploads, and interaction with
knowledge through Retrieval-Augmented Generation (RAG). These are goals, not
claims about currently implemented functionality.

Repository: https://github.com/aditya1236kumar/Luma--a-living-library

## Target stack

- Frontend: React, TypeScript, Vite, Tailwind CSS, Framer Motion, React Router,
  and TanStack Query.
- Backend: Java 25, Spring Boot, Spring Security, Spring Data JPA, Hibernate,
  and Maven.
- Database: PostgreSQL, pgvector, Flyway, and Redis only when justified.
- AI: Spring AI, Apache PDFBox, and configurable embedding and language model
  providers.
- Infrastructure: Docker, Docker Compose, GitHub Actions, and OpenAPI documentation.

## Engineering rules

1. Follow SOLID principles and clean code practices.
2. Use a modular monolithic architecture.
3. Organize backend code by business feature.
4. Maintain clear separation of responsibilities.
5. Use DTOs instead of directly exposing database entities.
6. Implement proper input validation and error handling.
7. Never hardcode credentials or API keys.
8. Never fabricate search results, statistics, or AI responses.
9. Implement accessible, responsive interfaces.
10. Write meaningful automated tests alongside features.
11. Avoid unnecessary dependencies and overengineering.
12. Preserve Luma's existing brand identity.
13. Use real API integrations for production functionality.
14. Clearly distinguish development fixtures from real data.
15. Keep documentation synchronized with implementation.
16. Preserve working functionality during migration.
17. Use stable, mutually compatible dependency versions; verify compatibility
    when selecting or upgrading dependencies.
18. Never claim an unimplemented feature is complete.

## Working process

Develop phase by phase. Complete only the phase the user explicitly requests.
Do not automatically proceed to subsequent phases. Establishing these standards
does not authorize an implementation phase.

Before each phase:

- Inspect the existing repository.
- Identify dependencies and potential conflicts.
- Explain the proposed architecture and decisions.

During each phase:

- Make actual code changes.
- Follow established conventions.
- Keep unrelated functionality intact.
- Add appropriate tests.

After each phase:

- Run relevant builds, tests, and validation checks; accurately report anything
  that was not run or could not be verified.
- Summarize files created and modified.
- Explain what was implemented and the important engineering concepts.
- Provide local execution instructions.
- Mention remaining limitations.
- Provide a suggested Git commit message.
- Update DEVELOPMENT.md with completed work, validation, and remaining work.

Existing behavior that conflicts with these standards must be recorded honestly
and addressed within an explicitly requested phase. Do not silently expand scope.
