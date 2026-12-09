import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import org.apache.ibatis.session.*;
import org.apache.ibatis.reflection.*;
import org.apache.ibatis.builder.xml.*;
import com.agentsquad.squad.v2.mapper.*;
import com.agentsquad.squad.v2.po.*;
void bindingProbe(Class<?> mapperType, Object row) throws Exception {
    var config = new Configuration();
    var method = mapperType.getMethod("insertBatch", List.class);
    var parameters = new ParamNameResolver(config, method).getNamedParams(new Object[]{List.of(row)});
    var resource = "mapper/" + mapperType.getSimpleName() + ".xml";
    try (var input = Files.newInputStream(Path.of("server/v2-server/src/main/resources", resource))) {
        new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse();
    }
    try {
        config.getMappedStatement(mapperType.getName()+".insertBatch").getBoundSql(parameters);
        System.out.println(mapperType.getSimpleName()+": UNEXPECTED_SUCCESS");
    } catch (Exception failure) {
        var cause = failure;
        while (cause.getCause() instanceof Exception nested) cause=nested;
        System.out.println(mapperType.getSimpleName()+": "+cause.getClass().getSimpleName()+": "+cause.getMessage());
    }
}
bindingProbe(AgentVersionToolMapper.class, new AgentVersionToolPO());
bindingProbe(AgentVersionSubagentMapper.class, new AgentVersionSubagentPO());
import com.baomidou.mybatisplus.core.*;
import org.apache.ibatis.mapping.*;
import org.apache.ibatis.transaction.jdbc.*;
import org.apache.ibatis.datasource.unpooled.*;
var mpConfig = new MybatisConfiguration();
mpConfig.setEnvironment(new Environment("no-database-execution",new JdbcTransactionFactory(),new UnpooledDataSource()));
mpConfig.addMapper(ChatConvMapper.class);
var factory = new MybatisSqlSessionFactoryBuilder().build(mpConfig);
var update = new ChatConvPO();
update.setId(1L);
update.setLastUpdaterId(100018L);
update.setArchivedAt(null);
var statement=mpConfig.getMappedStatement(ChatConvMapper.class.getName()+".updateById");
System.out.println("unarchive-null SQL: "+statement.getBoundSql(Map.of("et",update)).getSql().replaceAll("\\s+"," "));
update.setArchivedAt(Instant.parse("2026-11-28T01:34:21.947Z"));
System.out.println("archive-nonnull SQL: "+statement.getBoundSql(Map.of("et",update)).getSql().replaceAll("\\s+"," "));
/exit
