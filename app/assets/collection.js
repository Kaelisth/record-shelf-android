(() => {
  const rows = [
    ['pink','つよがるガール','ぼっちぼろまる',2024,'#d35c91','pink','neon'],
    ['shikai','視界の隅 朽ちる音 (新川崎(仮))','トゲナシトゲアリ',2024,'#d4c2b8','hero','band'],
    ['thorn','棘アリ','トゲナシトゲアリ',2024,'#75869f','thorn','spring'],
    ['bonds','雑踏、僕らの街','トゲナシトゲアリ',2024,'#dacd88','bonds','prism'],
    ['aimer','カタオモイ - From THE FIRST TAKE','Aimer',2022,'#9fc3d0','aimer','paper'],
    ['omokage','おもかげ (produced by Vaundy)','milet, Aimer & 幾田りら',2021,'#b49a85','omokage','coast'],
    ['psycho','Sweet but Psycho (Acoustic)','Ava Max',2018,'#515153','psycho','glass'],
    ['dark','The Dark Side of the Moon','Pink Floyd',1973,'#605e41','dark','drift'],
    ['band','結束バンド','結束バンド',2022,'#ba7683','band','amber'],
    ['green','誰にもなれない私だから','トゲナシトゲアリ',2024,'#a3b05d','green','echo'],
    ['moon','四季ノ唄','MINMI',2004,'#77749f','moon','night'],
    ['wire','The College Dropout','Kanye West',2004,'#b5956d','wire','orbit'],
  ];
  const lyricRows = [
    [0, 'また夜が明ければお別れ', '天亮的时候又要分别了', 'ma ta yo ga a ke re ba o wa ka re'],
    [16, '夢は遠きまぼろしに', '梦境化作遥远的幻影', 'yu me ha to o ki ma bo ro shi ni'],
    [32, 'あなたを追いかけ', '追寻着你的身影', 'a na ta o o i ka ke']
  ];
  const recordings = {
    night: ['Moonlit Window',48.2], band: ['Signal at Dusk',43.2], neon: ['Neon Underpass',38.3],
    paper: ['Folded Letters',52.2], drift: ['Cloud Reflection',57.6], coast: ['Avenida Azul',39.3],
    glass: ['Strings In Rain',46.2], prism: ['Prism Steps',34.2], spring: ['April Platform',32.3],
    orbit: ['Velvet Orbit',48.7], amber: ['Amber Transit',45.1], echo: ['Evening Quartet',46.9]
  };
  const albums = [], tracks = [];
  for (const [id,title,artist,year,color,image,clip] of rows) {
    const trackId = 'demo-'+id, cover = 'art/'+image+'.jpg';
    albums.push({id,title,artist,year,color,cover,tracks:[trackId]});
    tracks.push({id:trackId,title:id === 'wire'?'Through The Wire':title,artist,cover,albumId:id,uri:'asset:///audio/'+clip+'.m4a',demo:true,demoTitle:recordings[clip][0],duration:recordings[clip][1],lyrics:id==='moon'?lyricRows:[]});
  }
  window.collection = {albums,tracks};
})();
