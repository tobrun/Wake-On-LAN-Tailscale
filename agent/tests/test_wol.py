import pytest

from wol_agent.wol import magic_packet


def test_magic_packet_layout():
    packet = magic_packet("01:23:45:67:89:ab")
    assert len(packet) == 102
    assert packet[:6] == b"\xff" * 6
    assert packet[6:] == bytes.fromhex("0123456789ab") * 16


def test_magic_packet_rejects_bad_mac():
    with pytest.raises(ValueError):
        magic_packet("01:23:45")
