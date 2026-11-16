package bo.edu.umss.mercado.statistics;

import bo.edu.umss.mercado.data.CanonicalJson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Casos sintéticos para contrastar el motor JavaScript contra Commons Statistics del backend. */
class OfflineStatisticsContractTest {
    @Test void exportBackendReferenceCases() throws Exception {
        var cases=new ArrayList<Map<String,Object>>();
        var inputs=new ArrayList<long[][]>(List.of(new long[][]{},new long[][]{{0,0},{0,0}},new long[][]{{20,10},{10,20}},new long[][]{{1,4},{4,1}},new long[][]{{0,20,10},{0,10,20},{0,0,0}},new long[][]{{50000,1},{1,50000}},new long[][]{{70,18,7,11},{15,5,3,9}}));
        var random=new Random(427);
        for(int k=0;k<30;k++){int rows=2+random.nextInt(6),cols=2+random.nextInt(6);long[][] counts=new long[rows][cols];for(var row:counts)for(int j=0;j<cols;j++)row[j]=random.nextInt(120);inputs.add(counts);}
        for(var counts:inputs)for(boolean independent:List.of(false,true))for(boolean exploratory:List.of(false,true)){
            var table=StatisticalMath.contingency(counts,independent,false,.05,exploratory);
            cases.add(Map.of("counts",counts,"independent",independent,"exploratory",exploratory,"expected",table,"comparison",ChiSquareDetails.comparison(table),"details",ChiSquareDetails.describe(table)));
        }
        var path=Path.of(".codex-tmp/offline-statistics-contract.json");Files.createDirectories(path.getParent());Files.writeString(path,CanonicalJson.json(cases));
    }
}
