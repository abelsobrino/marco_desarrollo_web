package pe.edu.utp.chambacerca;
final class ReputationRules {
 private ReputationRules(){}
 static String level(long done,long reviews,double average,double completion){
  if(done>=30&&reviews>=15&&average>=4.5&&completion>=90)return "Destacado";
  if(done>=15&&reviews>=8&&average>=4.2&&completion>=85)return "Profesional";
  if(done>=5&&reviews>=3&&average>=4.0&&completion>=80)return "Experimentado";
  return "Principiante";
 }
}
