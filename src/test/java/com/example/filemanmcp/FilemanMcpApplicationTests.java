package com.example.filemanmcp;

import com.example.filemanmcp.info.ServerInfoController;
import com.example.filemanmcp.info.ServerInfoTools;
import com.example.filemanmcp.info.model.ServerInfo;
import com.example.filemanmcp.log.LogController;
import com.example.filemanmcp.log.LogTools;
import com.example.filemanmcp.system.SystemController;
import com.example.filemanmcp.system.SystemTools;
import com.example.filemanmcp.system.model.FileStoreInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Smoke test: the context must start with the MCP server auto-configuration on the
 * classpath, and both surfaces must actually be wired.
 *
 * <p>
 * The log directory is pointed at the JVM temp directory so the test does not depend on
 * {@code ./sample_logs} existing on the machine running the build.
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
                this.context.getBean(ServerInfoTools.class), this.context.getBean(LogController.class),
                this.context.getBean(SystemController.class), this.context.getBean(ServerInfoController.class)))
                .doesNotContainNull();
    }

    @Test
    void diskUsageReportsRealFileSystemsAndLocatesTheLogDirectory() {
        List<FileStoreInfo> stores = this.context.getBean(SystemTools.class).getDiskUsage();

        assertThat(stores).isNotEmpty();
        assertThat(stores).allSatisfy((store) -> {
            assertThat(store.mount()).isNotBlank();
            assertThat(store.usedPercent()).isBetween(0.0, 100.0);
        });
        // The log directory lives on exactly one file system, and this test points it at the
        // temp directory, so it must be found.
        assertThat(stores.stream().filter(FileStoreInfo::containsLogDirectory)).hasSize(1);
    }

    @Test
    void serverInfoReflectsTheRunningConfiguration() {
        ServerInfo info = this.context.getBean(ServerInfoTools.class).getServerInfo();

        assertThat(info.name()).isEqualTo("fileman-mcp");
        assertThat(info.mcpEndpoint()).isEqualTo("/mcp");
        assertThat(info.logDirectory()).isEqualTo(Path.of(System.getProperty("java.io.tmpdir"))
                .toAbsolutePath()
                .normalize()
                .toString());
        assertThat(info.logDirectoryReadable()).isTrue();
        assertThat(info.searchEngine()).isIn("grep", "java");
        assertThat(info.uptimeSeconds()).isNotNegative();
    }

}
