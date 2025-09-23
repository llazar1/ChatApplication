package rs.raf.pds.v4.z5;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import rs.raf.pds.v4.z5.messages.MessageRecord;

class Room {
    final String name;
    final String owner;
    final Set<String> members = new HashSet<>();
    final Set<String> invited = new HashSet<>();
    final List<MessageRecord> history = new ArrayList<>();

    Room(String name, String owner) {
        this.name = name;
        this.owner = owner;
        if (owner != null && !owner.isBlank()) {
            members.add(owner); // kreator je automatski član
        }
    }

    synchronized void addMember(String username) {
        members.add(username);
        invited.remove(username); // ako je bio pozvan, više nije u pendingu
    }

    synchronized boolean isMember(String username) {
        return members.contains(username);
    }

    synchronized boolean isOwner(String username) {
        return owner != null && owner.equals(username);
    }

    synchronized void invite(String username) {
        if (!isMember(username)) {
            invited.add(username);
        }
    }

    synchronized boolean isInvited(String username) {
        return invited.contains(username);
    }

    synchronized void append(MessageRecord mr) {
        history.add(mr);
    }

    synchronized List<MessageRecord> lastN(int n) {
        if (history.isEmpty()) return new ArrayList<>();
        int from = Math.max(0, history.size() - n);
        return new ArrayList<>(history.subList(from, history.size()));
    }

    synchronized List<MessageRecord> before(long beforeId, int limit) {
        List<MessageRecord> res = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && res.size() < limit; i--) {
            MessageRecord mr = history.get(i);
            if (mr.getId() < beforeId) {
                res.add(0, mr); // zadrži rastući redosled
            }
        }
        return res;
    }

    // NOVO: izmeni poruku ako postoji i ako je autor 'username'
    synchronized MessageRecord editMessage(long id, String username, String newText) {
        for (MessageRecord mr : history) {
            if (mr.getId() == id) {
                if (!username.equals(mr.getFrom())) {
                    return null; // nije vlasnik poruke
                }
                mr.setText(newText);
                mr.setEdited(true);
                mr.setEditedAt(System.currentTimeMillis());
                return mr;
            }
        }
        return null; // nije nađeno
    }
}