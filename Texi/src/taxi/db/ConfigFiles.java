package taxi.db;

import java.io.File;

/**
 * 설정 파일(db.properties, map.properties)을 어느 폴더에서 읽을지 정한다.
 *
 * 기본은 "프로그램을 실행한 폴더" 다. (Eclipse 에서 Texi 프로젝트로 실행하면 Texi 폴더)
 * 그런데 Spring 서버(server-a)를 Eclipse 에서 실행하면 실행 폴더가 server-a 가 되어 파일을 못 찾는다.
 * 그때를 위해 시스템 속성 taxi.config.dir 로 폴더를 지정할 수 있게 했다.
 *   예) java -Dtaxi.config.dir=../Texi ...   또는 코드에서 System.setProperty("taxi.config.dir", ...)
 */
public final class ConfigFiles {

    /** 설정 폴더를 지정하는 시스템 속성 이름 */
    public static final String DIR_PROPERTY = "taxi.config.dir";

    private ConfigFiles() {
    }

    /** 설정 파일의 위치. taxi.config.dir 이 없으면 실행 폴더 기준 */
    public static File file(String name) {
        String dir = System.getProperty(DIR_PROPERTY);
        return (dir == null || dir.isBlank()) ? new File(name) : new File(dir, name);
    }
}
