package iuh.fit.channelservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = "channel.secret.encryption-key=dGVzdC1vbmx5LWtleS0zMi1ieXRlcy0hIS0xMjM0NTY=")
class ChannelServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
