package ma.fiq.submission.service.analysis;



import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ImageTextTest {
    @Test
    void aLinkCutByTheEdgeOfABubbleIsOneLinkAgain() {
        assertThat(MediaReader.tidy("Payez 19 DH sur http://amana-\ncolis.example/payer\nMerci")).isEqualTo("Payez 19 DH sur http://amana-colis.example/payer\nMerci");
        assertThat(MediaReader.tidy("Le site http://exemple.ma\nMerci")).isEqualTo("Le site http://exemple.ma\nMerci");
    }

    @Test
    void theNumberOfAnArabicLineComesFirst() {
        assertThat(MediaReader.tidy("\u200Fنزيدو الأساتذة .1\n\n \nPage d'accueil .4\f")).isEqualTo("1. نزيدو الأساتذة\nPage d'accueil .4");
    }
}
