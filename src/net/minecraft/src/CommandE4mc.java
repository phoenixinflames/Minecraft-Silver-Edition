package net.minecraft.src;

import java.util.List;

/** mcplus: /e4mc [status|stop|restart] - controls online hosting of a LAN world. */
public class CommandE4mc extends CommandBase {
    @Override
    public String getCommandName() {
        return "e4mc";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 4;
    }

    @Override
    public String getCommandUsage(ICommandSender var1) {
        return "/e4mc <status|stop|restart>";
    }

    @Override
    public void processCommand(ICommandSender var1, String[] var2) {
        String sub = var2.length > 0 ? var2[0].toLowerCase() : "status";
        if ("stop".equals(sub)) {
            mcplus.e4mc.E4mc.stop();
            var1.sendChatToPlayer(ChatMessageComponent.createFromText("Online hosting stopped. LAN still works."));
        } else if ("restart".equals(sub)) {
            if (!mcplus.e4mc.E4mc.restart()) {
                throw new CommandException("Open your world to LAN first.");
            }
        } else if ("status".equals(sub)) {
            var1.sendChatToPlayer(ChatMessageComponent.createFromText("e4mc: " + mcplus.e4mc.E4mc.status()));
        } else {
            throw new WrongUsageException(this.getCommandUsage(var1));
        }
    }

    @Override
    public List addTabCompletionOptions(ICommandSender var1, String[] var2) {
        return var2.length == 1 ? getListOfStringsMatchingLastWord(var2, new String[]{"status", "stop", "restart"}) : null;
    }
}
