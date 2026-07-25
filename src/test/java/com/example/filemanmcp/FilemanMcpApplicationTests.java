package com.example.filemanmcp;

import com.example.filemanmcp.log.LogController;
import com.example.filemanmcp.log.LogTools;
import com.example.filemanmcp.system.SystemController;
import com.example.filemanmcp.system.SystemTools;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Smoke test: the context must start with the MCP server auto-configuration on the
 * classpath, and both surfaces must actually be wired.
 *
 * <p>
 * The log directory is pointed at the JVM temp directory so the test does not depend on
 * {@code ./logs} existing on the machine running the build.
 */
@SpringBootTest(properties = "fileman.logs.directory=${java.io.tmpdir}")
class FilemanMcpApplicationTests {

    @Autowired
    private ApplicationContext context;

	@Test
	void contextLoads() {
        assertThat(this.context).isNotNull();
    }

    @Test
    void bothSurfacesAreWired() {
        assertThat(List.of(this.context.getBean(LogTools.class), this.context.getBean(SystemTools.class),
                this.context.getBean(LogController.class), this.context.getBean(SystemController.class)))
                .doesNotContainNull();
	}

}
