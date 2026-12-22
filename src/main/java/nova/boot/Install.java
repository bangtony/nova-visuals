package nova.boot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/** Runs on its own after the game: waits until it is closed and puts the new JAR into the mods folder. */
final class Install {
    public static void main(String[] args) throws Exception {
        var game=ProcessHandle.of(Long.parseLong(args[0]));
        if(game.isPresent()) game.get().onExit().get(120,TimeUnit.SECONDS);
        Path next=Path.of(args[1]),target=Path.of(args[2]),part=target.resolveSibling(target.getFileName()+".part");
        for(int attempt=0;;attempt++) {
            try {
                Files.copy(next,part,StandardCopyOption.REPLACE_EXISTING);
                // The previous version stays in the update folder in case the user wants it back.
                Files.copy(target,next.resolveSibling("previous.jar.bak"),StandardCopyOption.REPLACE_EXISTING);
                Files.move(part,target,StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(next);
                System.out.println("Installed "+next.getFileName());
                return;
            } catch(IOException e) {
                if(attempt==40) throw e;
                Thread.sleep(500);
            }
        }
    }
}
