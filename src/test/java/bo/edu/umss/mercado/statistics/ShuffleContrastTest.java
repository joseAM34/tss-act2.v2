package bo.edu.umss.mercado.statistics;

import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import bo.edu.umss.mercado.statistics.ShuffleContrast.Dimension;
import static org.assertj.core.api.Assertions.*;

class ShuffleContrastTest {
    private static Dimension single(int options,int... answers){return new Dimension(options,Arrays.stream(answers).mapToObj(List::of).toList());}
    private static double p(Map<String,Object> result){return (double)result.get("p");}

    /** Diez personas, cinco con posgrado: contando todos los repartos posibles, 4 contra 1 sale 52 de 252 veces y 5 contra 0, 2 de 252. */
    @Test void smallTablesGiveTheExactProbabilityOfCountingEveryDeal(){
        var degree=single(2,0,0,0,0,0,1,1,1,1,1);
        var mild=ShuffleContrast.categories(List.of(degree,single(2,0,0,0,0,1,0,1,1,1,1)),ShuffleContrast.SHUFFLES);
        assertThat(p(mild)).isCloseTo(52/252d,within(.015));
        assertThat(mild).containsEntry("related",false).containsEntry("n",10).containsEntry("shuffles",10_000);
        var strong=ShuffleContrast.categories(List.of(degree,single(2,0,0,0,0,0,1,1,1,1,1)),ShuffleContrast.SHUFFLES);
        assertThat(p(strong)).isCloseTo(2/252d,within(.004));
        assertThat(strong).containsEntry("related",true).containsEntry("statistic",10.0);
        assertThat(((List<Integer>)strong.get("bins")).stream().mapToInt(Integer::intValue).sum()).isEqualTo(10_000);
    }

    @Test void withEnoughDataItAgreesWithChiSquareAndRepeatsTheSameResult(){
        long[][] table={{30,20,10},{20,25,25},{10,15,35}};
        var rows=new ArrayList<List<Integer>>();var columns=new ArrayList<List<Integer>>();
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)for(int k=0;k<table[i][j];k++){rows.add(List.of(i));columns.add(List.of(j));}
        var dimensions=List.of(new Dimension(3,rows),new Dimension(3,columns));
        var chi=StatisticalMath.contingency(table,true,false,.05);
        var shuffled=ShuffleContrast.categories(dimensions,ShuffleContrast.SHUFFLES);
        assertThat((double)shuffled.get("statistic")).isCloseTo((double)chi.get("chi_square"),within(1e-9));
        assertThat(p(shuffled)).isCloseTo((double)chi.get("p"),within(.002));
        assertThat(ShuffleContrast.categories(dimensions,ShuffleContrast.SHUFFLES)).isEqualTo(shuffled);
        var cube=ShuffleContrast.cube(dimensions);
        assertThat(cube.observed()).containsExactly(30,20,10,20,25,25,10,15,35);
        var expected=((List<List<Double>>)chi.get("expected")).stream().flatMap(List::stream).toList();
        for(int i=0;i<9;i++)assertThat(cube.expected()[i]).isCloseTo(expected.get(i),within(1e-9));
    }

    /** Cuarenta envíos, diez por combinación de X e Y, y Z marca si X e Y coinciden: de a dos no se ve nada, las tres juntas sí. */
    @Test void aCubeFindsWhatPairsHide(){
        var x=new int[40];var y=new int[40];var z=new int[40];
        for(int i=0;i<40;i++){x[i]=i%2;y[i]=i/2%2;z[i]=x[i]==y[i]?1:0;}
        var dimensions=List.of(single(2,x),single(2,y),single(2,z));
        var cube=ShuffleContrast.cube(dimensions);
        assertThat(cube.expected()).containsOnly(5.0);
        assertThat(cube.observed()).containsExactly(0,10,10,0,10,0,0,10);
        assertThat(cube.statistic()).isCloseTo(40,within(1e-9));
        assertThat(ShuffleContrast.categories(dimensions,2000)).containsEntry("related",true);
        assertThat(p(ShuffleContrast.categories(dimensions.subList(0,2),2000))).isEqualTo(1.0);
    }

    @Test void multipleSelectionKeepsEachSubmissionTogether(){
        var chosen=new ArrayList<List<Integer>>();var group=new ArrayList<List<Integer>>();
        for(int i=0;i<30;i++){group.add(List.of(i%2));chosen.add(i%2==0?List.of(0,1):List.of(2));}
        var dimensions=List.of(new Dimension(3,chosen),new Dimension(2,group));
        var cube=ShuffleContrast.cube(dimensions);
        assertThat(cube.n()).isEqualTo(30);
        assertThat(cube.observed()).containsExactly(15,0,15,0,0,15);
        assertThat(cube.expected()).containsOnly(7.5);
        assertThat(ShuffleContrast.categories(dimensions,2000)).containsEntry("related",true).containsEntry("reached",0L);
    }

    @Test void magnitudesUseTheOrderOfTheValues(){
        assertThat(ShuffleContrast.ranks(List.of(5.,1.,5.,9.))).containsExactly(2.5,1,2.5,4);
        var groups=single(2,IntStream.range(0,20).map(i->i/10).toArray());
        var values=IntStream.range(0,20).mapToObj(i->i==19?1_000_000.:(double)i).toList();
        var apart=ShuffleContrast.magnitude(groups,values,2000);
        // H de Kruskal-Wallis con dos grupos de diez sin mezclar: 12/(20·21)·(55²+155²)/10 − 3·21.
        assertThat((double)apart.get("statistic")).isCloseTo(12/420d*(55*55+155*155)/10-63,within(1e-9));
        assertThat(apart).containsEntry("related",true);
        var mixed=single(2,IntStream.range(0,20).map(i->i%2).toArray());
        assertThat(ShuffleContrast.magnitude(mixed,values,2000)).containsEntry("related",false);
    }

    /** Sin relación, la prueba solo debe equivocarse cerca de 5 de cada 100 veces, también con tablas de pocos casos. */
    @Test void falseAlarmsStayNearFivePercentWithSparseTables(){
        var random=new Random(7);int alarms=0,runs=600;
        for(int r=0;r<runs;r++){
            var a=random.ints(40,0,5).toArray();var b=random.ints(40,0,5).map(v->v==4?0:v).toArray();
            if(Boolean.TRUE.equals(ShuffleContrast.categories(List.of(single(5,a),single(5,b)),400).get("related")))alarms++;
        }
        assertThat(alarms/(double)runs).isBetween(.02,.08);
    }

    @Test void theOrderInWhichSubmissionsWereSavedDoesNotChangeTheResult(){
        var random=new Random(3);var chosen=new ArrayList<List<Integer>>();var group=new ArrayList<List<Integer>>();var values=new ArrayList<Double>();
        for(int i=0;i<50;i++){chosen.add(random.nextInt(3)==0?List.of(2,0):List.of(random.nextInt(3)));group.add(List.of(random.nextInt(4)));values.add((double)random.nextInt(12));}
        var order=new ArrayList<>(IntStream.range(0,50).boxed().toList());Collections.shuffle(order,random);
        var one=new Dimension(3,chosen);var other=new Dimension(4,group);
        var moved=new Dimension(3,order.stream().map(chosen::get).map(list->list.reversed()).toList());var movedGroup=new Dimension(4,order.stream().map(group::get).toList());
        assertThat(ShuffleContrast.categories(List.of(moved,movedGroup),2000)).isEqualTo(ShuffleContrast.categories(List.of(one,other),2000));
        assertThat(ShuffleContrast.magnitude(movedGroup,order.stream().map(values::get).toList(),2000)).isEqualTo(ShuffleContrast.magnitude(other,values,2000));
    }

    @Test void withoutVariationOrDataThereIsNoResult(){
        assertThat(ShuffleContrast.categories(List.of(single(2,0,1,0),single(2,1,1,1)),100)).containsEntry("status","SIN_VARIACION").containsEntry("p",null);
        assertThat(ShuffleContrast.categories(List.of(new Dimension(2,List.of()),new Dimension(2,List.of())),100)).containsEntry("status","SIN_DATOS");
        assertThat(ShuffleContrast.magnitude(single(2,0,1,0),List.of(4.,4.,4.),100)).containsEntry("status","SIN_VARIACION");
        assertThatThrownBy(()->ShuffleContrast.categories(List.of(single(2,0,1),single(2,1)),100)).isInstanceOf(IllegalArgumentException.class);
    }
}
