package com.example.filemanmcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the Fileman MCP server.
 *
 * <p>
 * The application runs as an agent <em>on</em> the machine it reports about. It exposes
 * two parallel, read-only surfaces backed by the same services:
 * <ul>
 * <li>an MCP server (Streamable-HTTP, default endpoint {@code /mcp}) for LLM clients such
 * as GitHub Copilot or Claude;</li>
 * <li>a REST API documented with OpenAPI / Swagger UI for humans and scripts.</li>
 * </ul>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class FilemanMcpApplication {

	public static void main(String[] args) {
		SpringApplication.run(FilemanMcpApplication.class, args);
	}

}
